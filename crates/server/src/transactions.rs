use crate::cards::{self, CardDetail};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::web::JsonBody;
use crate::{AppState, accounts, backups, categories, session};
use axum::{
    Json,
    extract::{Path, Query},
};
use jiff::civil::Date;
use keel_core::text::normalize;
use keel_core::transaction::{EntryRole, Order, Split, TransactionKind, compose};
use rusqlite::{Connection, OptionalExtension, named_params, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;
use uuid::Uuid;

#[derive(Debug, Clone, Serialize, Deserialize, TS)]
#[ts(export)]
pub struct TransactionInput {
    /// Created by the device. Repeating the request does not duplicate the transaction.
    pub id: String,
    #[ts(type = "string")]
    pub date: Date,
    pub kind: TransactionKind,
    pub account_id: String,
    pub to_account_id: Option<String>,
    /// In cents. A negative expense or income is a refund. In adjustments and opening
    /// balances it carries the sign with which it affects the account.
    pub amount: i64,
    pub to_amount: Option<i64>,
    pub category_id: Option<String>,
    pub description: String,
    pub note: String,
    pub tags: Vec<String>,
    pub charges_gmf: bool,
    /// To split it among several categories. They add up to the amount.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    #[ts(as = "Option<Vec<Split>>", optional)]
    pub splits: Vec<Split>,
    /// When the money of a transfer arrived on another day.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[ts(type = "string", optional)]
    pub to_date: Option<Date>,
    /// Only for what touches a card. When editing, without it nothing changes.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[ts(optional)]
    pub card: Option<CardDetail>,
}

impl TransactionInput {
    /// The required fields. Everything else starts empty.
    pub fn new(
        id: String,
        date: Date,
        kind: TransactionKind,
        account_id: String,
        amount: i64,
    ) -> Self {
        Self {
            id,
            date,
            kind,
            account_id,
            to_account_id: None,
            amount,
            to_amount: None,
            category_id: None,
            description: String::new(),
            note: String::new(),
            tags: vec![],
            charges_gmf: false,
            splits: vec![],
            to_date: None,
            card: None,
        }
    }
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct TransactionEdit {
    pub version: i64,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: TransactionInput,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Transaction {
    pub id: String,
    pub date: String,
    pub kind: TransactionKind,
    pub description: String,
    pub note: String,
    pub tags: Vec<String>,
    pub version: i64,
    /// The assistant proposed it.
    pub assistant: bool,
    pub entries: Vec<EntryView>,
    pub card: Option<CardDetail>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct EntryView {
    pub account_id: String,
    pub amount: i64,
    pub role: EntryRole,
    pub category_id: Option<String>,
    /// Only if it differs from the transaction's.
    pub date: Option<String>,
    /// Confirmed by the bank.
    pub verified: bool,
}

#[derive(Debug, Default, Deserialize, TS)]
#[ts(export, optional_fields)]
pub struct TransactionFilter {
    pub text: Option<String>,
    pub account_id: Option<String>,
    /// Includes its subcategories. `none` finds those without one.
    pub category_id: Option<String>,
    /// Leaves the subcategories out.
    pub direct: Option<bool>,
    pub kind: Option<TransactionKind>,
    #[ts(type = "string", optional)]
    pub from: Option<Date>,
    #[ts(type = "string", optional)]
    pub to: Option<Date>,
    pub tag: Option<String>,
    /// Whether it is confirmed in the filter's account. Requires `account_id`.
    pub verified: Option<bool>,
    pub before: Option<String>,
    pub limit: Option<u32>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct TransactionPage {
    pub transactions: Vec<Transaction>,
    /// Sent as `before` to request the next page.
    pub next: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct TransactionRef {
    pub id: String,
    pub version: i64,
}

#[derive(Debug, Deserialize, TS)]
#[serde(tag = "action", rename_all = "snake_case")]
#[ts(export)]
pub enum BatchChange {
    Categorize {
        category_id: Option<String>,
    },
    Tag {
        tag: String,
    },
    ChangeDate {
        #[ts(type = "string")]
        date: Date,
    },
    Verify {
        account_id: String,
        verified: bool,
    },
    Delete,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct Batch {
    pub transactions: Vec<TransactionRef>,
    pub change: BatchChange,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct BatchResult {
    pub applied: usize,
    /// Transfers, adjustments or kinds the change does not apply to.
    pub skipped: usize,
}

pub fn check_id(id: &str) -> ApiResult<String> {
    Uuid::parse_str(id)
        .map(|u| u.hyphenated().to_string())
        .map_err(|_| ApiError::Invalid(ErrorCode::InvalidId))
}

pub fn check_date(date: Date) -> ApiResult<()> {
    if (1990..=2100).contains(&date.year()) {
        Ok(())
    } else {
        Err(ApiError::Invalid(ErrorCode::DateOutOfRange))
    }
}

fn changed_elsewhere() -> ApiError {
    ApiError::Conflict(ErrorCode::TransactionChanged)
}

/// Saves the transaction, its entries and tags. Must run inside a database transaction.
pub fn insert(c: &Connection, d: &TransactionInput, now: i64) -> ApiResult<()> {
    validate_texts(d)?;
    let request = serde_json::to_string(d).map_err(|e| ApiError::Internal(e.to_string()))?;
    c.prepare_cached(
        "INSERT INTO transactions (id, date, kind, description, note, search_text, request_fingerprint, created_at, updated_at)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?8)",
    )?
    .execute(params![
        d.id,
        d.date.to_string(),
        d.kind.code(),
        d.description.trim(),
        d.note.trim(),
        search_text_of(d),
        session::fingerprint(&request),
        now
    ])?;
    save_entries(c, d)?;
    cards::save_detail(c, d)?;
    save_tags(c, &d.id, &d.tags)
}

fn validate_texts(d: &TransactionInput) -> ApiResult<()> {
    check_date(d.date)?;
    if let Some(f) = d.to_date {
        check_date(f)?;
    }
    if d.description.chars().count() > 200 || d.note.chars().count() > 2000 {
        return Err(ApiError::Invalid(ErrorCode::TextTooLong));
    }
    Ok(())
}

fn search_text_of(d: &TransactionInput) -> String {
    normalize(&format!("{} {}", d.description.trim(), d.note.trim()))
}

fn save_entries(c: &Connection, d: &TransactionInput) -> ApiResult<()> {
    for category in d.splits.iter().filter_map(|p| p.category_id.as_ref()).chain(&d.category_id) {
        categories::validate(c, category, d.kind)?;
    }
    let target = d.to_account_id.as_deref();
    let order = Order {
        kind: d.kind,
        amount: d.amount,
        category_id: d.category_id.clone(),
        splits: d.splits.clone(),
        source: accounts::for_rules(c, &d.account_id)?,
        target: target.map(|id| accounts::for_rules(c, id)).transpose()?,
        to_amount: d.to_amount,
        charges_gmf: d.charges_gmf,
    };
    let mut s = c.prepare_cached(
        "INSERT INTO entries (transaction_id, account_id, amount, role, category_id, date)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
    )?;
    for p in compose(&order)? {
        let category = match p.role {
            EntryRole::Gmf => Some(categories::GMF),
            EntryRole::Main => p.category_id.as_deref(),
        };
        let date = d
            .to_date
            .filter(|f| *f != d.date && target == Some(p.account_id.as_str()))
            .map(|f| f.to_string());
        s.execute(params![d.id, p.account_id, p.amount, p.role.code(), category, date])?;
    }
    Ok(())
}

fn save_tags(c: &Connection, id: &str, tags: &[String]) -> ApiResult<()> {
    if tags.len() > 20 {
        return Err(ApiError::Invalid(ErrorCode::TooManyTags));
    }
    for name in tags.iter().map(|e| e.trim()).filter(|e| !e.is_empty()) {
        if name.chars().count() > 40 {
            return Err(ApiError::Invalid(ErrorCode::TagTooLong));
        }
        c.prepare_cached("INSERT INTO tags (name) VALUES (?1) ON CONFLICT DO NOTHING")?
            .execute([name])?;
        c.prepare_cached(
            "INSERT INTO transaction_tags SELECT ?1, id FROM tags WHERE name = ?2
             ON CONFLICT DO NOTHING",
        )?
        .execute([id, name])?;
    }
    Ok(())
}

pub fn find(c: &Connection, id: &str) -> ApiResult<Transaction> {
    type Main = (String, String, String, String, i64, bool);
    let (date, kind, description, note, version, assistant): Main = c
        .prepare_cached(
            "SELECT date, kind, description, note, version, assistant FROM transactions
             WHERE id = ?1 AND deleted_at IS NULL",
        )?
        .query_row([id], |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?, f.get(4)?, f.get(5)?)))
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::TransactionNotFound))?;
    let entries = c
        .prepare_cached(
            "SELECT p.account_id, p.amount, p.role, p.category_id, p.date,
                    v.amount IS sum(p.amount) OVER (PARTITION BY p.account_id)
             FROM entries p LEFT JOIN verified v
               ON v.transaction_id = p.transaction_id AND v.account_id = p.account_id
             WHERE p.transaction_id = ?1 ORDER BY p.id",
        )?
        .query_map([id], |f| {
            Ok(EntryView {
                account_id: f.get(0)?,
                amount: f.get(1)?,
                role: if f.get_ref(2)?.as_str()? == "gmf" {
                    EntryRole::Gmf
                } else {
                    EntryRole::Main
                },
                category_id: f.get(3)?,
                date: f.get(4)?,
                verified: f.get(5)?,
            })
        })?
        .collect::<Result<_, _>>()?;
    let tags = c
        .prepare_cached(
            "SELECT e.name FROM transaction_tags me JOIN tags e ON e.id = me.tag_id
             WHERE me.transaction_id = ?1 ORDER BY e.name",
        )?
        .query_map([id], |f| f.get(0))?
        .collect::<Result<_, _>>()?;
    let kind = TransactionKind::from_code(&kind)
        .ok_or_else(|| ApiError::Internal(format!("unknown kind: {kind}")))?;
    let card = cards::detail_of(c, id)?;
    Ok(Transaction {
        id: id.to_owned(),
        date,
        kind,
        description,
        note,
        tags,
        version,
        assistant,
        entries,
        card,
    })
}

pub async fn create(
    e: AppState,
    JsonBody(mut d): JsonBody<TransactionInput>,
) -> ApiResult<Json<Transaction>> {
    d.id = check_id(&d.id)?;
    if d.kind == TransactionKind::Opening {
        return Err(ApiError::Invalid(ErrorCode::OpeningNeedsAccount));
    }
    let now = e.clock.seconds();
    e.db.write(move |c| {
        let prior: Option<String> = c
            .query_row("SELECT request_fingerprint FROM transactions WHERE id = ?1", [&d.id], |f| {
                f.get(0)
            })
            .optional()?;
        if let Some(fingerprint) = prior {
            let request =
                serde_json::to_string(&d).map_err(|e| ApiError::Internal(e.to_string()))?;
            if fingerprint != session::fingerprint(&request) {
                return Err(ApiError::Conflict(ErrorCode::TransactionAlreadySaved));
            }
            return Ok(Json(find(c, &d.id)?));
        }
        insert(c, &d, now)?;
        Ok(Json(find(c, &d.id)?))
    })
    .await
}

pub async fn show_one(e: AppState, Path(id): Path<String>) -> ApiResult<Json<Transaction>> {
    let id = check_id(&id)?;
    e.db.read(move |c| Ok(Json(find(c, &id)?))).await
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(ed): JsonBody<TransactionEdit>,
) -> ApiResult<Json<Transaction>> {
    let mut d = ed.data;
    d.id = check_id(&id)?;
    let now = e.clock.seconds();
    e.db.write(move |c| {
        change(c, &d, ed.version, now)?;
        Ok(Json(find(c, &d.id)?))
    })
    .await
}

/// Rewrites a transaction, only if nobody changed it since that version.
pub fn change(c: &Connection, d: &TransactionInput, version: i64, now: i64) -> ApiResult<()> {
    validate_texts(d)?;
    let current = find(c, &d.id)?;
    if current.version != version {
        return Err(changed_elsewhere());
    }
    let is_opening = current.kind == TransactionKind::Opening;
    if is_opening != (d.kind == TransactionKind::Opening) || (is_opening && d.account_id != d.id) {
        return Err(ApiError::Invalid(ErrorCode::OpeningCannotConvert));
    }
    c.execute(
        "UPDATE transactions SET date = ?2, kind = ?3, description = ?4, note = ?5, search_text = ?6,
                version = version + 1, updated_at = ?7 WHERE id = ?1",
        params![
            d.id,
            d.date.to_string(),
            d.kind.code(),
            d.description.trim(),
            d.note.trim(),
            search_text_of(d),
            now
        ],
    )?;
    c.execute("DELETE FROM entries WHERE transaction_id = ?1", [&d.id])?;
    c.execute("DELETE FROM transaction_tags WHERE transaction_id = ?1", [&d.id])?;
    save_entries(c, d)?;
    cards::save_detail(c, d)?;
    save_tags(c, &d.id, &d.tags)
}

/// A saved transaction as it would be typed, and its version. `None` if it is split: that needs the form.
pub fn as_input(c: &Connection, id: &str) -> ApiResult<Option<(TransactionInput, i64)>> {
    let t = find(c, id)?;
    let date = |text: &str| -> ApiResult<Date> {
        text.parse().map_err(|_| ApiError::Internal(format!("wrong date: {text}")))
    };
    let mains: Vec<_> = t.entries.iter().filter(|p| p.role == EntryRole::Main).collect();
    let (source, target) = match (t.kind, mains.as_slice()) {
        (TransactionKind::Expense | TransactionKind::Income, [one]) => (*one, None),
        (TransactionKind::Transfer, [a, b]) if a.amount < 0 => (*a, Some(*b)),
        (TransactionKind::Transfer, [a, b]) => (*b, Some(*a)),
        _ => return Ok(None),
    };
    let (currencies, on_card): (i64, bool) = c
        .prepare_cached(
            "SELECT count(DISTINCT a.currency), max(a.role = 'card')
             FROM entries p JOIN accounts a ON a.id = p.account_id WHERE p.transaction_id = ?1",
        )?
        .query_row([id], |f| Ok((f.get(0)?, f.get(1)?)))?;
    let amount = if t.kind == TransactionKind::Income { source.amount } else { -source.amount };
    let mut d =
        TransactionInput::new(t.id, date(&t.date)?, t.kind, source.account_id.clone(), amount);
    if let Some(p) = target {
        d.to_amount = (currencies > 1).then_some(p.amount);
        d.to_account_id = Some(p.account_id.clone());
        d.to_date = p.date.as_deref().map(date).transpose()?;
    } else {
        d.category_id.clone_from(&source.category_id);
    }
    d.charges_gmf = t.entries.iter().any(|p| p.role == EntryRole::Gmf);
    // One that is no longer on a card may still have what it was there.
    d.card = t.card.filter(|_| on_card);
    (d.description, d.note, d.tags) = (t.description, t.note, t.tags);
    Ok(Some((d, t.version)))
}

#[derive(Deserialize)]
pub struct Version {
    version: i64,
}

pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<BatchResult>> {
    let batch = Batch {
        transactions: vec![TransactionRef { id, version: v.version }],
        change: BatchChange::Delete,
    };
    let now = e.clock.seconds();
    e.db.write(move |c| Ok(Json(apply_batch(c, &batch, now)?))).await
}

pub async fn batch(e: AppState, JsonBody(d): JsonBody<Batch>) -> ApiResult<Json<BatchResult>> {
    if d.transactions.is_empty() || d.transactions.len() > 500 {
        return Err(ApiError::Invalid(ErrorCode::BatchSize));
    }
    let now = e.clock.seconds();
    e.db.write(move |c| Ok(Json(apply_batch(c, &d, now)?))).await
}

/// Starts over: every transaction but the opening balances, with a backup taken just before.
pub async fn delete_all(e: AppState) -> ApiResult<Json<BatchResult>> {
    backups::before(&e, "delete-all").await?;
    let now = e.clock.seconds();
    e.db.write(move |c| {
        // Counted before: the interest of a loan follows its payment on its own.
        let sql =
            "SELECT count(*) FROM transactions WHERE deleted_at IS NULL AND kind <> 'opening'";
        let applied: i64 = c.query_row(sql, [], |f| f.get(0))?;
        c.execute(
            "UPDATE transactions SET deleted_at = ?1, updated_at = ?1, version = version + 1
             WHERE deleted_at IS NULL AND kind <> 'opening'",
            [now],
        )?;
        // What was imported and is gone can be imported again.
        c.execute(
            "DELETE FROM imported WHERE kind = 'transaction'
               AND entity_id IN (SELECT id FROM transactions WHERE deleted_at IS NOT NULL)",
            [],
        )?;
        Ok(Json(BatchResult { applied: usize::try_from(applied).unwrap_or(0), skipped: 0 }))
    })
    .await
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct RestoreInput {
    pub ids: Vec<String>,
}

/// Undoes a deletion. Those already active do not change.
pub async fn restore(
    e: AppState,
    JsonBody(d): JsonBody<RestoreInput>,
) -> ApiResult<Json<BatchResult>> {
    if d.ids.len() > 500 {
        return Err(ApiError::Invalid(ErrorCode::BatchSize));
    }
    let now = e.clock.seconds();
    e.db.write(move |c| {
        let mut applied = 0;
        for id in &d.ids {
            let archived = c
                .prepare_cached(
                    "SELECT 1 FROM entries p JOIN accounts a ON a.id = p.account_id
                     WHERE p.transaction_id = ?1 AND a.archived = 1",
                )?
                .exists([id])?;
            if archived {
                return Err(ApiError::Invalid(ErrorCode::AccountArchived));
            }
            applied += c
                .prepare_cached(
                    "UPDATE transactions SET deleted_at = NULL, version = version + 1, updated_at = ?2
                     WHERE id = ?1 AND deleted_at IS NOT NULL",
                )?
                .execute(params![id, now])?;
        }
        Ok(Json(BatchResult { applied, skipped: d.ids.len() - applied }))
    })
    .await
}

/// All or nothing: if a transaction changed elsewhere, none is modified.
pub(crate) fn apply_batch(c: &Connection, d: &Batch, now: i64) -> ApiResult<BatchResult> {
    let mut r = BatchResult { applied: 0, skipped: 0 };
    // All are checked first: deleting a payment takes its interest along, which may be in the list.
    let mut list = vec![];
    for m in &d.transactions {
        let current = find(c, &m.id)?;
        if current.version != m.version {
            return Err(changed_elsewhere());
        }
        list.push((m, current));
    }
    for (m, current) in list {
        let applies = match &d.change {
            BatchChange::Categorize { category_id } => {
                let main_entries =
                    current.entries.iter().filter(|p| p.role == EntryRole::Main).count();
                // A split one has several categories: they are changed by editing it.
                let has_category = main_entries == 1
                    && matches!(current.kind, TransactionKind::Expense | TransactionKind::Income);
                let compatible = match category_id {
                    Some(category) if has_category => {
                        match categories::validate(c, category, current.kind) {
                            Ok(()) => true,
                            Err(ApiError::Invalid(_)) => false,
                            Err(x) => return Err(x),
                        }
                    }
                    _ => has_category,
                };
                if compatible {
                    c.prepare_cached(
                        "UPDATE entries SET category_id = ?2 WHERE transaction_id = ?1 AND role = 'main'",
                    )?
                    .execute(params![m.id, category_id])?;
                }
                compatible
            }
            BatchChange::Tag { tag } => {
                save_tags(c, &m.id, std::slice::from_ref(tag))?;
                true
            }
            BatchChange::ChangeDate { date } => {
                check_date(*date)?;
                c.prepare_cached("UPDATE transactions SET date = ?2 WHERE id = ?1")?
                    .execute(params![m.id, date.to_string()])?;
                true
            }
            BatchChange::Verify { account_id, verified } => {
                verify(c, &m.id, account_id, *verified)?;
                // Confirming does not change the transaction: its version stays the same.
                r.applied += 1;
                continue;
            }
            // The opening balance is corrected, not deleted.
            BatchChange::Delete if current.kind == TransactionKind::Opening => false,
            BatchChange::Delete => {
                // It is kept flagged: a repeated request does not revive it.
                c.prepare_cached("UPDATE transactions SET deleted_at = ?2 WHERE id = ?1")?
                    .execute(params![m.id, now])?;
                true
            }
        };
        if applies {
            c.prepare_cached(
                "UPDATE transactions SET version = version + 1, updated_at = ?2 WHERE id = ?1",
            )?
            .execute(params![m.id, now])?;
            r.applied += 1;
        } else {
            r.skipped += 1;
        }
    }
    Ok(r)
}

/// Marks or unmarks a transaction as seen in the account's statement.
pub fn verify(c: &Connection, id: &str, account_id: &str, verified: bool) -> ApiResult<()> {
    let sql = if verified {
        "INSERT INTO verified (transaction_id, account_id, amount)
         SELECT transaction_id, account_id, sum(amount) FROM entries
         WHERE transaction_id = ?1 AND account_id = ?2 GROUP BY 1, 2
         ON CONFLICT DO UPDATE SET amount = excluded.amount"
    } else {
        "DELETE FROM verified WHERE transaction_id = ?1 AND account_id = ?2"
    };
    c.prepare_cached(sql)?.execute([id, account_id])?;
    Ok(())
}

pub async fn list(
    e: AppState,
    Query(f): Query<TransactionFilter>,
) -> ApiResult<Json<TransactionPage>> {
    e.db.read(move |c| Ok(Json(show(c, &f)?))).await
}

/// What a filter asks of the transaction `m`. The list and the export share it.
pub const MATCHES: &str = "m.deleted_at IS NULL
   AND (:from IS NULL OR m.date >= :from)
   AND (:to IS NULL OR m.date <= :to)
   AND (:kind IS NULL OR m.kind = :kind)
   AND (:pattern IS NULL OR m.search_text LIKE :pattern ESCAPE '\\')
   AND (:account IS NULL OR EXISTS (
         SELECT 1 FROM entries p WHERE p.transaction_id = m.id AND p.account_id = :account))
   AND (:category IS NULL
        OR (:category = 'none' AND m.kind IN ('expense','income') AND EXISTS (
              SELECT 1 FROM entries p WHERE p.transaction_id = m.id
                AND p.role = 'main' AND p.category_id IS NULL))
        OR EXISTS (
              SELECT 1 FROM entries p JOIN categories k ON k.id = p.category_id
              WHERE p.transaction_id = m.id
                AND (k.id = :category OR (:direct IS NOT 1 AND k.parent_id = :category))))
   AND (:tag IS NULL OR EXISTS (
         SELECT 1 FROM transaction_tags me JOIN tags e ON e.id = me.tag_id
         WHERE me.transaction_id = m.id AND e.name = :tag))
   AND (:verified IS NULL OR :verified = EXISTS (
         SELECT 1 FROM verified v WHERE v.transaction_id = m.id AND v.account_id = :account
           AND v.amount = (SELECT sum(amount) FROM entries p
                          WHERE p.transaction_id = m.id AND p.account_id = :account)))";

impl TransactionFilter {
    /// The searched text, as a pattern for `LIKE`.
    pub fn pattern(&self) -> Option<String> {
        self.text.as_deref().map(str::trim).filter(|t| !t.is_empty()).map(|t| {
            let t = normalize(t).replace('\\', "\\\\").replace('%', "\\%").replace('_', "\\_");
            format!("%{t}%")
        })
    }
}

pub(crate) fn show(c: &Connection, f: &TransactionFilter) -> ApiResult<TransactionPage> {
    let limit = f.limit.unwrap_or(50).clamp(1, 200);
    let (date_limit, id_limit) = match f.before.as_deref().map(|a| a.split_once('|')) {
        None => (None, None),
        Some(Some((date, id))) => (Some(date), Some(id)),
        Some(None) => return Err(ApiError::Invalid(ErrorCode::InvalidPage)),
    };
    let mut s = c.prepare_cached(&format!(
        "SELECT m.id, m.date FROM transactions m
         WHERE {MATCHES} AND (:date_limit IS NULL OR (m.date, m.id) < (:date_limit, :id_limit))
         ORDER BY m.date DESC, m.id DESC LIMIT :limit"
    ))?;
    let mut rows: Vec<(String, String)> = s
        .query_map(
            named_params! {
                ":date_limit": date_limit,
                ":id_limit": id_limit,
                ":from": f.from.map(|d| d.to_string()),
                ":to": f.to.map(|d| d.to_string()),
                ":kind": f.kind.map(TransactionKind::code),
                ":pattern": f.pattern(),
                ":account": f.account_id,
                ":category": f.category_id,
                ":direct": f.direct,
                ":tag": f.tag,
                ":verified": f.verified,
                ":limit": limit + 1,
            },
            |r| Ok((r.get(0)?, r.get(1)?)),
        )?
        .collect::<Result<_, _>>()?;
    let next = if rows.len() > limit as usize {
        rows.pop();
        rows.last().map(|(id, date)| format!("{date}|{id}"))
    } else {
        None
    };
    let transactions = rows.iter().map(|(id, _)| find(c, id)).collect::<ApiResult<_>>()?;
    Ok(TransactionPage { transactions, next })
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Suggestions {
    pub account_id: Option<String>,
    /// The most used in the last 90 days, in descending order.
    pub categories: Vec<String>,
    pub descriptions: Vec<UsedDescription>,
    pub tags: Vec<String>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct UsedDescription {
    pub description: String,
    pub kind: TransactionKind,
    pub account_id: String,
    pub category_id: Option<String>,
}

pub async fn suggestions(e: AppState) -> ApiResult<Json<Suggestions>> {
    let today = e.clock.today();
    let from = today
        .checked_sub(jiff::Span::new().days(90))
        .map_err(|x| ApiError::Internal(x.to_string()))?
        .to_string();
    e.db.read(move |c| {
        let account_id = c
            .query_row(
                "SELECT p.account_id FROM entries p JOIN transactions m ON m.id = p.transaction_id
                 JOIN accounts a ON a.id = p.account_id AND a.archived = 0
                 WHERE m.deleted_at IS NULL AND m.kind = 'expense' AND m.date >= ?1
                   AND NOT EXISTS (SELECT 1 FROM loans WHERE account_id = a.id)
                 GROUP BY 1 ORDER BY count(*) DESC, max(m.created_at) DESC LIMIT 1",
                [&from],
                |f| f.get(0),
            )
            .optional()?;
        let categories = c
            .prepare_cached(
                "SELECT p.category_id FROM entries p JOIN transactions m ON m.id = p.transaction_id
                 JOIN categories k ON k.id = p.category_id AND k.archived = 0 AND k.system = 0
                 WHERE m.deleted_at IS NULL AND m.date >= ?1
                 GROUP BY 1 ORDER BY count(*) DESC, max(m.created_at) DESC LIMIT 12",
            )?
            .query_map([&from], |f| f.get(0))?
            .collect::<Result<_, _>>()?;
        // With max(), SQLite takes the other columns from the most recent row.
        let descriptions = c
            .prepare_cached(
                "SELECT m.description, m.kind, p.account_id, p.category_id, max(m.date || m.id)
                 FROM transactions m JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
                 WHERE m.deleted_at IS NULL AND m.description <> '' AND m.kind IN ('expense','income')
                 GROUP BY m.search_text, m.kind ORDER BY 5 DESC LIMIT 200",
            )?
            .query_map([], |f| {
                Ok(UsedDescription {
                    description: f.get(0)?,
                    kind: if f.get_ref(1)?.as_str()? == "income" {
                        TransactionKind::Income
                    } else {
                        TransactionKind::Expense
                    },
                    account_id: f.get(2)?,
                    category_id: f.get(3)?,
                })
            })?
            .collect::<Result<_, _>>()?;
        let tags = c
            .prepare_cached("SELECT name FROM tags ORDER BY name LIMIT 200")?
            .query_map([], |f| f.get(0))?
            .collect::<Result<_, _>>()?;
        Ok(Json(Suggestions { account_id, categories, descriptions, tags }))
    })
    .await
}
