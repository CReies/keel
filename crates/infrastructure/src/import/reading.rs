//! Rows read from a statement or a CSV.

use super::{Comparison, Effect, Record, entity};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::web::JsonBody;
use crate::{AppState, accounts, backups, cards};
use axum::Json;
use jiff::{ToSpan, civil::Date};
use keel_application::transactions::{self, Transaction, TransactionInput, TransactionWrites};
use keel_domain::cards::CardNature;
use keel_domain::statements::{self, CardStatement, Product, Row, Statement};
use keel_domain::text::normalize;
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap};
use ts_rs::TS;
use uuid::Uuid;

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct StatementText {
    file: String,
    lines: Vec<String>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ParsedStatements {
    pub products: Vec<ProductStatements>,
    /// Files that are not a known statement.
    pub unread: Vec<String>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ProductStatements {
    pub product: Product,
    /// The Keel account it belongs to, if recognized.
    pub account_id: Option<String>,
    /// One per period, from oldest to newest.
    pub statements: Vec<Statement>,
    pub duplicates: usize,
    /// A statement is missing between these dates.
    #[ts(type = "Array<[string, string]>")]
    pub gaps: Vec<(Date, Date)>,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct Cutoff {
    #[ts(type = "string")]
    to: Date,
    balance: i64,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct Reading {
    pub account_id: String,
    pub product: Option<Product>,
    pub rows: Vec<Row>,
    /// Bank balances to compare against.
    pub cutoffs: Vec<Cutoff>,
    /// Positions of the rows that are not imported.
    #[serde(default)]
    pub skip: Vec<usize>,
    /// Positions that come in as a new transaction even if they resemble another.
    #[serde(default)]
    pub separate: Vec<usize>,
    /// Of a card, the statements the rows come from, in the same order.
    #[serde(default)]
    #[ts(as = "Option<Vec<CardStatement>>", optional)]
    pub cards: Vec<CardStatement>,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct Readings {
    file: String,
    readings: Vec<Reading>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum RowStatus {
    New,
    /// Came in with an earlier import.
    AlreadyImported,
    /// Belongs to a transaction recorded by hand: it gets confirmed.
    Matches,
    /// It is the other half of a transaction in another account.
    Transfer,
    Skipped,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ReadRow {
    pub row: Row,
    pub status: RowStatus,
    /// What it ended up as, unless it was skipped.
    pub transaction: Option<Transaction>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ReadingResult {
    pub account_id: String,
    pub rows: Vec<ReadRow>,
    pub comparisons: Vec<Comparison>,
}

/// Recognizes the statements among the texts sent. Saves nothing.
pub async fn read_statements(
    e: AppState,
    JsonBody(texts): JsonBody<Vec<StatementText>>,
) -> ApiResult<Json<ParsedStatements>> {
    e.db.read(move |c| {
        let mut unread = vec![];
        let mut groups: BTreeMap<&str, Vec<Statement>> = BTreeMap::new();
        for t in texts {
            match statements::read(&t.lines) {
                Some(x) => groups.entry(x.product.code()).or_default().push(x),
                None => unread.push(t.file),
            }
        }
        let products = groups
            .into_values()
            .map(|list| {
                let (product, total) = (list[0].product, list.len());
                let statements = statements::sort(list);
                Ok(ProductStatements {
                    product,
                    account_id: account_for(c, product)?,
                    duplicates: total - statements.len(),
                    gaps: statements::gaps(&statements),
                    statements,
                })
            })
            .collect::<ApiResult<_>>()?;
        Ok(Json(ParsedStatements { products, unread }))
    })
    .await
}

/// The account used last time or, failing that, the one named after the product.
pub fn account_for(c: &Connection, product: Product) -> ApiResult<Option<String>> {
    if let Some(id) = entity(c, "reading", "product", product.code())? {
        return Ok(Some(id));
    }
    let mut s = c.prepare_cached("SELECT id, name FROM accounts WHERE archived = 0")?;
    let accounts: Vec<(String, String)> =
        s.query_map([], |f| Ok((f.get(0)?, f.get(1)?)))?.collect::<Result<_, _>>()?;
    let mut equal = accounts.into_iter().filter(|(_, n)| Product::by_name(n) == Some(product));
    let first = equal.next();
    Ok(if equal.next().is_none() { first.map(|(id, _)| id) } else { None })
}

pub async fn preview(
    e: AppState,
    JsonBody(d): JsonBody<Readings>,
) -> ApiResult<Json<Vec<ReadingResult>>> {
    let now = e.clock.seconds();
    e.db.preview(move |c| Ok(Json(import(c, &d, now)?))).await
}

pub async fn confirm(
    e: AppState,
    JsonBody(d): JsonBody<Readings>,
) -> ApiResult<Json<Vec<ReadingResult>>> {
    backups::before(&e, "import").await?;
    let now = e.clock.seconds();
    e.db.write(move |c| Ok(Json(import(c, &d, now)?))).await
}

fn import(c: &Connection, d: &Readings, now: i64) -> ApiResult<Vec<ReadingResult>> {
    let log = Record::open(c, "reading", &d.file, now)?;
    d.readings
        .iter()
        .map(|l| {
            accounts::for_rules(&Sqlite(c), &l.account_id)?;
            if let Some(p) = l.product {
                remember_product(&log, p, &l.account_id)?;
            }
            let mut keys = RowKeys::default();
            let mut rows = Vec::with_capacity(l.rows.len());
            for (i, row) in l.rows.iter().enumerate() {
                let key = keys.of(&l.account_id, row);
                let (status, id) = if row.amount == 0 || l.skip.contains(&i) {
                    (RowStatus::Skipped, None)
                } else {
                    let (status, id) =
                        register(&log, &l.account_id, row, &key, l.separate.contains(&i))?;
                    (status, Some(id))
                };
                let transaction = match (status, id) {
                    // It may have been deleted after being imported: it still does not come back in.
                    (RowStatus::AlreadyImported, Some(id)) => {
                        transactions::find(&Sqlite(c), &id).ok()
                    }
                    (_, Some(id)) => Some(transactions::find(&Sqlite(c), &id)?),
                    (_, None) => None,
                };
                rows.push(ReadRow { row: row.clone(), status, transaction });
            }
            if let Some(p) = l.product {
                let list: Vec<&CardStatement> = l.cards.iter().collect();
                cards::statements::save_imported(&log, &l.account_id, p, &list)?;
            }
            let comparisons = l
                .cutoffs
                .iter()
                .map(|x| log.compare(&l.account_id, x.to, x.balance))
                .collect::<ApiResult<_>>()?;
            Ok(ReadingResult { account_id: l.account_id.clone(), rows, comparisons })
        })
        .collect()
}

pub fn remember_product(r: &Record, product: Product, account_id: &str) -> ApiResult<()> {
    r.c.execute(
        "DELETE FROM imported WHERE source = 'reading' AND kind = 'product' AND key = ?1",
        [product.code()],
    )?;
    r.record("reading", "product", product.code(), account_id, Effect::Linked, None)
}

/// Identity of each row. Two identical purchases on the same day are told apart by their order.
#[derive(Default)]
pub struct RowKeys(HashMap<String, usize>);

impl RowKeys {
    pub fn of(&mut self, account_id: &str, f: &Row) -> String {
        let base = format!("{account_id}|{}|{}|{}", f.date, f.amount, normalize(&f.description));
        let n = self.0.entry(base.clone()).or_default();
        *n += 1;
        format!("{base}|{n}")
    }
}

/// Recognizes the row or creates its transaction, and leaves it confirmed in the account.
pub fn register(
    r: &Record,
    account_id: &str,
    row: &Row,
    key: &str,
    separate: bool,
) -> ApiResult<(RowStatus, String)> {
    if let Some(id) = r.find("reading", "transaction", key)? {
        return Ok((RowStatus::AlreadyImported, id));
    }
    let (status, id, effect, detail) = if let Some((id, verified)) =
        if separate { None } else { matching(r.c, account_id, row)? }
    {
        let effect = if verified { Effect::Linked } else { Effect::Verified };
        (RowStatus::Matches, id, effect, None)
    } else if let Some((id, kind)) =
        if separate || !can_join(row) { None } else { opposite(r.c, account_id, row)? }
    {
        join(r, &id, account_id, row)?;
        (RowStatus::Transfer, id, Effect::Converted, Some(kind))
    } else {
        (RowStatus::New, create(r, account_id, row)?, Effect::Created, None)
    };
    Sqlite(r.c).verify(&id, account_id, true)?;
    r.record("reading", "transaction", key, &id, effect, detail.as_deref())?;
    Ok((status, id))
}

fn around(f: Date) -> ApiResult<(String, String)> {
    let error = |_| ApiError::Invalid(ErrorCode::InvalidDate);
    let from = f.checked_sub(3.days()).map_err(error)?;
    Ok((from.to_string(), f.checked_add(3.days()).map_err(error)?.to_string()))
}

/// A transaction with the same account and amount that no other row has claimed.
fn matching(c: &Connection, account_id: &str, f: &Row) -> ApiResult<Option<(String, bool)>> {
    let (from, to) = around(f.date)?;
    Ok(c.prepare_cached(
        "SELECT m.id, max(coalesce(p.date, m.date)) AS day, v.amount IS sum(p.amount)
         FROM transactions m
         JOIN entries p ON p.transaction_id = m.id AND p.account_id = ?1
         LEFT JOIN verified v ON v.transaction_id = m.id AND v.account_id = ?1
         WHERE m.deleted_at IS NULL AND m.kind <> 'opening'
           AND coalesce(p.date, m.date) BETWEEN ?2 AND ?3
           AND NOT EXISTS (SELECT 1 FROM imported i WHERE i.entity_id = m.id
                 AND i.source = 'reading' AND i.kind = 'transaction'
                 AND substr(i.key, 1, length(?1) + 1) = ?1 || '|')
         GROUP BY m.id HAVING sum(p.amount) = ?4
         ORDER BY abs(julianday(day) - julianday(?5)), m.id LIMIT 1",
    )?
    .query_row(params![account_id, from, to, f.amount, f.date.to_string()], |x| {
        Ok((x.get(0)?, x.get(2)?))
    })
    .optional()?)
}

/// On a card, only a payment or an advance has its other half in another account.
fn can_join(f: &Row) -> bool {
    f.nature.is_none_or(|n| matches!(n, CardNature::Payment | CardNature::Advance))
}

/// The other half of a transfer: same value, opposite sign, another account and no category.
/// If there is more than one candidate, none is chosen.
fn opposite(c: &Connection, account_id: &str, f: &Row) -> ApiResult<Option<(String, String)>> {
    let (from, to) = around(f.date)?;
    let mut s = c.prepare_cached(
        "SELECT m.id, m.kind FROM transactions m
         JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
         JOIN accounts a ON a.id = p.account_id
         LEFT JOIN card_details d ON d.transaction_id = m.id
         WHERE m.deleted_at IS NULL
           AND (m.kind IN ('expense','income') OR (m.kind = 'adjustment' AND d.nature = 'payment'))
           AND coalesce(d.nature, 'payment') IN ('payment','advance')
           AND m.date BETWEEN ?2 AND ?3 AND p.amount = ?4 AND p.category_id IS NULL
           AND a.id <> ?1 AND a.currency = (SELECT currency FROM accounts WHERE id = ?1)
           AND (SELECT count(*) FROM entries x WHERE x.transaction_id = m.id AND x.role = 'main') = 1
         LIMIT 2",
    )?;
    let mut found: Vec<(String, String)> = s
        .query_map(params![account_id, from, to, -f.amount], |x| Ok((x.get(0)?, x.get(1)?)))?
        .collect::<Result<_, _>>()?;
    Ok(if found.len() == 1 { found.pop() } else { None })
}

/// Turns an expense or income into a transfer. The source entry goes first.
fn join(r: &Record, id: &str, account_id: &str, f: &Row) -> ApiResult<()> {
    let (entry, other, amount, date): (i64, String, i64, String) = r.c.query_row(
        "SELECT p.id, p.account_id, p.amount, m.date FROM entries p
         JOIN transactions m ON m.id = p.transaction_id
         WHERE m.id = ?1 AND p.role = 'main'",
        [id],
        |x| Ok((x.get(0)?, x.get(1)?, x.get(2)?, x.get(3)?)),
    )?;
    let new = (account_id, f.amount, f.date.to_string());
    let prior = (other.as_str(), amount, date);
    let (source, target) = if f.amount < 0 { (new, prior) } else { (prior, new) };
    r.c.execute("DELETE FROM entries WHERE id = ?1", [entry])?;
    let mut s = r.c.prepare_cached(
        "INSERT INTO entries (transaction_id, account_id, amount, role, date)
         VALUES (?1, ?2, ?3, 'main', ?4)",
    )?;
    s.execute(params![id, source.0, source.1, None::<String>])?;
    s.execute(params![id, target.0, target.1, (target.2 != source.2).then_some(&target.2)])?;
    r.c.execute(
        "UPDATE transactions SET kind = 'transfer', date = ?2, version = version + 1,
                updated_at = ?3 WHERE id = ?1",
        params![id, source.2, r.now],
    )?;
    Ok(())
}

fn create(r: &Record, account_id: &str, f: &Row) -> ApiResult<String> {
    let id = Uuid::now_v7().to_string();
    let (kind, amount) = match f.nature {
        // It leaves an account that is not known yet: it is neither income nor an expense.
        Some(CardNature::Payment) => (TransactionKind::Adjustment, f.amount),
        // It subtracts from what was spent.
        Some(CardNature::Refund) => (TransactionKind::Expense, -f.amount),
        _ if f.amount < 0 => (TransactionKind::Expense, -f.amount),
        _ => (TransactionKind::Income, f.amount),
    };
    let description: String = f.description.chars().take(200).collect();
    // The category last given to something with that same description.
    let category_id =
        r.c.prepare_cached(
            "SELECT p.category_id FROM transactions m
             JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
             JOIN categories k ON k.id = p.category_id AND k.archived = 0
             WHERE m.deleted_at IS NULL AND m.kind = ?1 AND m.description = ?2 COLLATE NOCASE
             ORDER BY m.date DESC, m.id DESC LIMIT 1",
        )?
        .query_row([kind.code(), &description], |x| x.get(0))
        .optional()?;
    let category_id = match (category_id, f.nature) {
        (_, Some(CardNature::Payment)) => None,
        (None, Some(nature)) => cards::statements::category_for(r.c, nature)?,
        (known, _) => known,
    };
    let d = TransactionInput {
        category_id,
        description,
        ..TransactionInput::new(id.clone(), f.date, kind, account_id.into(), amount)
    };
    transactions::record(&Sqlite(r.c), &d, r.now)?;
    Ok(id)
}
