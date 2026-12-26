//! What the assistant understood, waiting for the user's word.

use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::files::{self, FileView, Owner};
use crate::sqlite::Sqlite;
use axum::{Json, extract::Path};
use jiff::ToSpan;
use keel_application::input::check_id;
use keel_application::transactions::{
    self, Batch, BatchChange, Transaction, TransactionInput, TransactionRef,
};
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, OptionalExtension, Row, params};
use serde::Serialize;
use ts_rs::TS;

/// A proposal nobody confirmed is no longer valid after a day.
const VALID: i64 = 24 * 60 * 60;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum ProposalStatus {
    Open,
    Confirmed,
    Cancelled,
    /// The user corrected it: there is another one.
    Replaced,
    Expired,
    /// It was confirmed and then deleted.
    Undone,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct ProposalView {
    /// Also of the transaction, once confirmed, unless it corrects one that was already saved.
    pub id: String,
    pub status: ProposalStatus,
    pub data: TransactionInput,
    /// It changes a transaction that was already saved, instead of adding one.
    pub changes_saved: bool,
    /// Only while it is open.
    pub similar: Vec<Similar>,
    /// The photos that go with the transaction when it is confirmed.
    pub files: Vec<FileView>,
}

/// Something that may be the same thing.
#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct Similar {
    pub date: String,
    pub description: String,
    /// Another proposal, still without confirming.
    pub waiting: bool,
}

pub(super) struct Stored {
    pub message_id: String,
    pub number: i64,
    pub view: ProposalView,
    pub change: Option<Change>,
    /// What the transaction was before the change.
    before: Option<String>,
}

/// The saved transaction that a proposal corrects.
#[derive(Debug, Clone)]
pub(super) struct Change {
    pub transaction_id: String,
    /// The proposal that recorded it, or that corrected it last.
    pub corrects: String,
    pub version: i64,
}

impl Stored {
    pub fn transaction_id(&self) -> &str {
        self.change.as_ref().map_or(&self.view.id, |k| &k.transaction_id)
    }
}

const COLUMNS: &str = "p.id, p.message_id, p.number, p.data, p.status, p.expires_at,
    EXISTS (SELECT 1 FROM transactions t
            WHERE t.id = coalesce(p.transaction_id, p.id) AND t.deleted_at IS NULL),
    p.transaction_id, p.corrects, p.version, p.before";

fn read_row(f: &Row, now: i64) -> rusqlite::Result<Stored> {
    let data: String = f.get(3)?;
    let alive: bool = f.get(6)?;
    let status = match f.get_ref(4)?.as_str()? {
        "open" if f.get::<_, i64>(5)? <= now => ProposalStatus::Expired,
        "open" => ProposalStatus::Open,
        "confirmed" if alive => ProposalStatus::Confirmed,
        "confirmed" => ProposalStatus::Undone,
        "cancelled" => ProposalStatus::Cancelled,
        _ => ProposalStatus::Replaced,
    };
    let change = match (f.get(7)?, f.get(8)?, f.get(9)?) {
        (Some(transaction_id), Some(corrects), Some(version)) => {
            Some(Change { transaction_id, corrects, version })
        }
        _ => None,
    };
    Ok(Stored {
        before: f.get(10)?,
        message_id: f.get(1)?,
        number: f.get(2)?,
        view: ProposalView {
            id: f.get(0)?,
            status,
            data: serde_json::from_str(&data).map_err(|_| rusqlite::Error::InvalidQuery)?,
            changes_saved: change.is_some(),
            similar: vec![],
            files: vec![],
        },
        change,
    })
}

pub(super) fn all(c: &Connection, conversation: &str, now: i64) -> ApiResult<Vec<Stored>> {
    let mut s = c.prepare_cached(&format!(
        "SELECT {COLUMNS} FROM proposals p JOIN messages m ON m.id = p.message_id
         WHERE m.conversation_id = ?1 ORDER BY p.number"
    ))?;
    let rows = s.query_map([conversation], |f| read_row(f, now))?;
    let mut list: Vec<Stored> = rows.collect::<Result<_, _>>()?;
    for p in &mut list {
        p.view.files = files::of(c, Owner::Proposal, &p.view.id)?;
    }
    Ok(list)
}

pub fn of_conversation(
    c: &Connection,
    conversation: &str,
    now: i64,
) -> ApiResult<Vec<(String, ProposalView)>> {
    all(c, conversation, now)?
        .into_iter()
        .map(|mut s| {
            if s.view.status == ProposalStatus::Open {
                s.view.similar = similar(c, &s.view.data, s.transaction_id(), now)?;
            }
            Ok((s.message_id, s.view))
        })
        .collect()
}

fn find(c: &Connection, id: &str, now: i64) -> ApiResult<Stored> {
    let mut p = c
        .prepare_cached(&format!("SELECT {COLUMNS} FROM proposals p WHERE p.id = ?1"))?
        .query_row([id], |f| read_row(f, now))
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::ProposalNotFound))?;
    p.view.files = files::of(c, Owner::Proposal, id)?;
    Ok(p)
}

/// One proposal, as it is now.
pub fn view(c: &Connection, id: &str, now: i64) -> ApiResult<ProposalView> {
    let mut p = find(c, id, now)?;
    if p.view.status == ProposalStatus::Open {
        p.view.similar = similar(c, &p.view.data, p.transaction_id(), now)?;
    }
    Ok(p.view)
}

/// Changes what is proposed. It still has to be confirmed.
pub fn revise(c: &Connection, id: &str, d: &TransactionInput, now: i64) -> ApiResult<()> {
    match find(c, id, now)?.view.status {
        ProposalStatus::Open => {}
        ProposalStatus::Expired => return Err(ApiError::Conflict(ErrorCode::ProposalExpired)),
        _ => return Err(ApiError::Conflict(ErrorCode::ProposalClosed)),
    }
    c.execute("UPDATE proposals SET data = ?2 WHERE id = ?1", [id, &to_json(d)?])?;
    Ok(())
}

/// Same account and same amount within three days, already recorded or proposed before.
/// Its own transaction, the one it corrects, does not count.
pub(super) fn similar(
    c: &Connection,
    d: &TransactionInput,
    own: &str,
    now: i64,
) -> ApiResult<Vec<Similar>> {
    let effect = if d.kind == TransactionKind::Income { d.amount } else { -d.amount };
    let (from, to) = (d.date.saturating_sub(3.days()), d.date.saturating_add(3.days()));
    let mut found: Vec<Similar> = c
        .prepare_cached(
            "SELECT m.date, m.description FROM entries p JOIN transactions m ON m.id = p.transaction_id
             WHERE p.account_id = ?1 AND p.role = 'main' AND m.deleted_at IS NULL
               AND m.date BETWEEN ?2 AND ?3 AND m.id <> ?5
             GROUP BY m.id HAVING sum(p.amount) = ?4 ORDER BY m.date DESC LIMIT 3",
        )?
        .query_map(params![d.account_id, from.to_string(), to.to_string(), effect, own], |f| {
            Ok(Similar { date: f.get(0)?, description: f.get(1)?, waiting: false })
        })?
        .collect::<Result<_, _>>()?;
    // The identifiers grow with time: only the later one of two says so.
    let mut s = c.prepare_cached(&format!(
        "SELECT {COLUMNS} FROM proposals p
         WHERE p.status = 'open' AND p.expires_at > ?1 AND p.id < ?2"
    ))?;
    for p in s.query_map(params![now, d.id], |f| read_row(f, now))? {
        let o = p?.view.data;
        let same = (o.kind, o.amount, &o.account_id) == (d.kind, d.amount, &d.account_id);
        if same && (from..=to).contains(&o.date) {
            let date = o.date.to_string();
            found.push(Similar { date, description: o.description, waiting: true });
        }
    }
    Ok(found)
}

pub(super) fn save(
    c: &Connection,
    message_id: &str,
    number: i64,
    d: &TransactionInput,
    change: Option<&Change>,
    files: &[String],
    now: i64,
) -> ApiResult<()> {
    c.prepare_cached(
        "INSERT INTO proposals
           (id, message_id, number, data, status, expires_at, transaction_id, corrects, version)
         VALUES (?1, ?2, ?3, ?4, 'open', ?5, ?6, ?7, ?8)",
    )?
    .execute(params![
        d.id,
        message_id,
        number,
        to_json(d)?,
        now + VALID,
        change.map(|k| &k.transaction_id),
        change.map(|k| &k.corrects),
        change.map(|k| k.version),
    ])?;
    files.iter().try_for_each(|file| files::link(c, Owner::Proposal, &d.id, file))
}

/// `true` if it was still open.
pub(super) fn set_status(c: &Connection, id: &str, status: &str) -> ApiResult<bool> {
    let sql = "UPDATE proposals SET status = ?2 WHERE id = ?1 AND status = 'open'";
    Ok(c.execute(sql, [id, status])? > 0)
}

fn to_json(d: &TransactionInput) -> ApiResult<String> {
    serde_json::to_string(d).map_err(|e| ApiError::Internal(e.to_string()))
}

fn note(c: &Connection, e: &AppState, action: &str) -> ApiResult<()> {
    super::turn::record(c, e, action, "", Default::default(), 0, 0)
}

/// Rewrites the saved transaction with what was proposed and gives what it was before.
pub(super) fn apply(
    c: &Connection,
    k: &Change,
    d: &TransactionInput,
    now: i64,
) -> ApiResult<TransactionInput> {
    let (before, _) = transactions::as_input(&Sqlite(c), &k.transaction_id)?
        .ok_or(ApiError::Conflict(ErrorCode::TransactionChanged))?;
    rewrite(c, k, d, now)?;
    Ok(before)
}

/// The transaction keeps its identifier, which is not that of the proposal.
fn rewrite(c: &Connection, k: &Change, d: &TransactionInput, now: i64) -> ApiResult<()> {
    let d = TransactionInput { id: k.transaction_id.clone(), ..d.clone() };
    Ok(transactions::change(&Sqlite(c), &d, k.version, now)?)
}

/// The photos of the proposal stay with the transaction.
fn hand_over(c: &Connection, proposal: &str, transaction: &str) -> ApiResult<()> {
    files::of(c, Owner::Proposal, proposal)?
        .iter()
        .try_for_each(|f| files::link(c, Owner::Transaction, transaction, &f.id))
}

/// Saves the transaction. Confirming twice, from one or from two places, saves it once.
pub fn confirm_one(
    c: &Connection,
    e: &AppState,
    id: &str,
    edited: Option<TransactionInput>,
) -> ApiResult<Transaction> {
    let now = e.clock.seconds();
    let p = find(c, id, now)?;
    match p.view.status {
        ProposalStatus::Open => {}
        ProposalStatus::Confirmed => {
            return Ok(transactions::find(&Sqlite(c), p.transaction_id())?);
        }
        ProposalStatus::Expired => return Err(ApiError::Conflict(ErrorCode::ProposalExpired)),
        _ => return Err(ApiError::Conflict(ErrorCode::ProposalClosed)),
    }
    let mut d = edited.unwrap_or(p.view.data);
    id.clone_into(&mut d.id);
    let allowed = matches!(
        d.kind,
        TransactionKind::Expense | TransactionKind::Income | TransactionKind::Transfer
    );
    if !allowed {
        return Err(ApiError::Invalid(ErrorCode::InvalidData));
    }
    if let Some(k) = &p.change {
        let before = to_json(&apply(c, k, &d, now)?)?;
        // One that it already had does not leave if this change is undone.
        c.execute(
            "DELETE FROM proposal_files WHERE proposal_id = ?1 AND file_id IN
               (SELECT file_id FROM transaction_files WHERE transaction_id = ?2)",
            [id, &k.transaction_id],
        )?;
        hand_over(c, id, &k.transaction_id)?;
        let saved = transactions::find(&Sqlite(c), &k.transaction_id)?;
        c.execute(
            "UPDATE proposals SET status = 'confirmed', data = ?2, before = ?3, version = ?4
             WHERE id = ?1",
            params![id, to_json(&d)?, before, saved.version],
        )?;
        c.execute("UPDATE proposals SET status = 'replaced' WHERE id = ?1", [&k.corrects])?;
        note(c, e, "correct")?;
        return Ok(saved);
    }
    transactions::record(&Sqlite(c), &d, now)?;
    hand_over(c, id, id)?;
    c.execute("UPDATE transactions SET assistant = 1 WHERE id = ?1", [id])?;
    c.execute(
        "UPDATE proposals SET status = 'confirmed', data = ?2 WHERE id = ?1",
        [id, &to_json(&d)?],
    )?;
    note(c, e, "confirm")?;
    Ok(transactions::find(&Sqlite(c), id)?)
}

pub fn resolve_cancel(c: &Connection, e: &AppState, id: &str) -> ApiResult<()> {
    let p = find(c, id, e.clock.seconds())?;
    match p.view.status {
        ProposalStatus::Confirmed => Err(ApiError::Conflict(ErrorCode::ProposalClosed)),
        _ => {
            if set_status(c, id, "cancelled")? {
                note(c, e, "cancel")?;
            }
            Ok(())
        }
    }
}

/// Deletes what was confirmed. It can still be recovered like any other deleted transaction.
/// If it was a correction, the transaction goes back to what it was before.
pub fn undo_one(c: &Connection, e: &AppState, id: &str) -> ApiResult<()> {
    let now = e.clock.seconds();
    let p = find(c, id, now)?;
    match p.view.status {
        ProposalStatus::Undone => Ok(()),
        ProposalStatus::Confirmed if p.change.is_some() => go_back(c, e, &p, now),
        ProposalStatus::Confirmed => {
            let version = transactions::find(&Sqlite(c), id)?.version;
            let batch = Batch {
                transactions: vec![TransactionRef { id: id.to_owned(), version }],
                change: BatchChange::Delete,
            };
            transactions::apply_batch(&Sqlite(c), &batch, now)?;
            note(c, e, "undo")
        }
        _ => Err(ApiError::Conflict(ErrorCode::ProposalClosed)),
    }
}

fn go_back(c: &Connection, e: &AppState, p: &Stored, now: i64) -> ApiResult<()> {
    let (Some(k), Some(before)) = (&p.change, &p.before) else {
        return Err(ApiError::Conflict(ErrorCode::ProposalClosed));
    };
    let before: TransactionInput =
        serde_json::from_str(before).map_err(|x| ApiError::Internal(x.to_string()))?;
    rewrite(c, k, &before, now)?;
    for f in &p.view.files {
        c.execute(
            "DELETE FROM transaction_files WHERE transaction_id = ?1 AND file_id = ?2",
            [&k.transaction_id, &f.id],
        )?;
    }
    let version = transactions::find(&Sqlite(c), &k.transaction_id)?.version;
    c.execute("UPDATE proposals SET status = 'cancelled' WHERE id = ?1", [&p.view.id])?;
    // The one before counts again, and it may be a correction too.
    let data = to_json(&TransactionInput { id: k.corrects.clone(), ..before })?;
    c.execute(
        "UPDATE proposals SET status = 'confirmed', data = ?2,
                version = CASE WHEN transaction_id IS NULL THEN NULL ELSE ?3 END
         WHERE id = ?1",
        params![k.corrects, data, version],
    )?;
    note(c, e, "undo")
}

/// The body is what the user corrected in the form. Without it, what was proposed.
pub async fn confirm(
    e: AppState,
    Path(id): Path<String>,
    body: axum::body::Bytes,
) -> ApiResult<Json<Transaction>> {
    let id = check_id(&id)?;
    let edited = if body.is_empty() {
        None
    } else {
        let d = serde_json::from_slice(&body);
        Some(d.map_err(|_| ApiError::Invalid(ErrorCode::InvalidData))?)
    };
    e.db.clone().write(move |c| Ok(Json(confirm_one(c, &e, &id, edited)?))).await
}

pub async fn cancel(e: AppState, Path(id): Path<String>) -> ApiResult<Json<()>> {
    e.db.clone().write(move |c| Ok(Json(resolve_cancel(c, &e, &id)?))).await
}

pub async fn undo(e: AppState, Path(id): Path<String>) -> ApiResult<Json<()>> {
    e.db.clone().write(move |c| Ok(Json(undo_one(c, &e, &id)?))).await
}
