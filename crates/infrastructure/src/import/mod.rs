//! Imports. They are rehearsed in full before being confirmed, do not duplicate when repeated
//! and can be undone.

pub mod actual;
pub mod cashew;
pub mod columns;
pub mod reading;

use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::{AppState, backups, cards};
use axum::{Json, extract::Path};
use jiff::civil::Date;
use keel_application::reconciliation::ReconciliationReads;
use keel_application::transactions::TransactionWrites;
use rusqlite::{Connection, OptionalExtension, params};
use serde::Serialize;
use ts_rs::TS;
use uuid::Uuid;

pub const MAX_SIZE: usize = 64 * 1024 * 1024;

/// What the bank says on a date against what Keel gives.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Comparison {
    #[ts(type = "string")]
    pub to: Date,
    pub bank: i64,
    pub keel: i64,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ImportRecord {
    pub id: String,
    pub source: String,
    pub file: String,
    /// Seconds since 1970.
    pub created_at: i64,
    pub undone: bool,
    /// Transactions it created that still exist.
    pub transactions: i64,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct Undone {
    pub deleted: usize,
    /// Accounts and categories that are kept because something else already uses them.
    pub kept: Vec<String>,
}

/// What the import did with each thing. Being able to undo it depends on this.
#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Effect {
    Created,
    /// It already existed: only the link is remembered.
    Linked,
    /// It already existed and became confirmed by the bank.
    Verified,
    /// It was an expense or income and became a transfer.
    Converted,
}

impl Effect {
    fn code(self) -> &'static str {
        match self {
            Self::Created => "created",
            Self::Linked => "linked",
            Self::Verified => "verified",
            Self::Converted => "converted",
        }
    }
}

/// The import in progress and the memory of all earlier ones.
pub struct Record<'c> {
    pub c: &'c Connection,
    pub id: String,
    pub now: i64,
}

impl<'c> Record<'c> {
    pub fn open(c: &'c Connection, source: &str, file: &str, now: i64) -> ApiResult<Self> {
        let id = Uuid::now_v7().to_string();
        let file: String = file.chars().take(200).collect();
        c.execute(
            "INSERT INTO imports (id, source, file, created_at) VALUES (?1, ?2, ?3, ?4)",
            params![id, source, file, now],
        )?;
        Ok(Self { c, id, now })
    }

    pub fn find(&self, source: &str, kind: &str, key: &str) -> ApiResult<Option<String>> {
        entity(self.c, source, kind, key)
    }

    /// Remembers the link. If it already existed, the first one is kept.
    pub fn record(
        &self,
        source: &str,
        kind: &str,
        key: &str,
        entity: &str,
        effect: Effect,
        detail: Option<&str>,
    ) -> ApiResult<()> {
        self.c
            .prepare_cached(
                "INSERT INTO imported (source, kind, key, entity_id, import_id, effect, detail)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7) ON CONFLICT DO NOTHING",
            )?
            .execute(params![source, kind, key, entity, self.id, effect.code(), detail])?;
        Ok(())
    }

    /// Compares with the bank and closes the account on every date that matches.
    pub fn compare(&self, account_id: &str, to: Date, bank: i64) -> ApiResult<Comparison> {
        let keel = Sqlite(self.c).balance_at(account_id, to)?;
        let already = self
            .c
            .prepare_cached("SELECT 1 FROM closings WHERE account_id = ?1 AND date = ?2")?
            .exists([account_id, &to.to_string()])?;
        if !already
            && keel_application::reconciliation::close_if_balanced(
                &Sqlite(self.c),
                account_id,
                to,
                bank,
                self.now,
            )?
        {
            let key = format!("{account_id}|{to}");
            self.record("reading", "closing", &key, account_id, Effect::Created, None)?;
        }
        Ok(Comparison { to, bank, keel })
    }
}

pub fn entity(c: &Connection, source: &str, kind: &str, key: &str) -> ApiResult<Option<String>> {
    Ok(c.prepare_cached(
        "SELECT entity_id FROM imported WHERE source = ?1 AND kind = ?2 AND key = ?3",
    )?
    .query_row([source, kind, key], |f| f.get(0))
    .optional()?)
}

pub async fn list(e: AppState) -> ApiResult<Json<Vec<ImportRecord>>> {
    e.db.read(|c| {
        let mut s = c.prepare_cached(
            "SELECT i.id, i.source, i.file, i.created_at, i.undone_at IS NOT NULL,
                    (SELECT count(DISTINCT m.id) FROM imported x
                     JOIN transactions m ON m.id = x.entity_id AND m.deleted_at IS NULL
                     WHERE x.import_id = i.id AND x.kind = 'transaction' AND x.effect = 'created')
             FROM imports i ORDER BY i.created_at DESC, i.id DESC LIMIT 100",
        )?;
        let rows = s
            .query_map([], |f| {
                Ok(ImportRecord {
                    id: f.get(0)?,
                    source: f.get(1)?,
                    file: f.get(2)?,
                    created_at: f.get(3)?,
                    undone: f.get(4)?,
                    transactions: f.get(5)?,
                })
            })?
            .collect::<Result<_, _>>()?;
        Ok(Json(rows))
    })
    .await
}

pub async fn undo(e: AppState, Path(id): Path<String>) -> ApiResult<Json<Undone>> {
    backups::before(&e, "undo").await?;
    let now = e.clock.seconds();
    e.db.write(move |c| Ok(Json(revert(c, &id, now)?))).await
}

struct LogEntry {
    kind: String,
    key: String,
    entity: String,
    effect: String,
    detail: Option<String>,
}

fn revert(c: &Connection, id: &str, now: i64) -> ApiResult<Undone> {
    let active = c.execute(
        "UPDATE imports SET undone_at = ?2 WHERE id = ?1 AND undone_at IS NULL",
        params![id, now],
    )?;
    if active == 0 {
        return Err(ApiError::NotFound(ErrorCode::ImportNotFound));
    }
    let entries: Vec<LogEntry> = c
        .prepare("SELECT kind, key, entity_id, effect, detail FROM imported WHERE import_id = ?1")?
        .query_map([id], |f| {
            Ok(LogEntry {
                kind: f.get(0)?,
                key: f.get(1)?,
                entity: f.get(2)?,
                effect: f.get(3)?,
                detail: f.get(4)?,
            })
        })?
        .collect::<Result<_, _>>()?;
    c.execute("DELETE FROM imported WHERE import_id = ?1", [id])?;
    cards::statements::revert_import(c, id)?;
    let of = |kind: &'static str| entries.iter().filter(move |a| a.kind == kind);

    let mut deleted = 0;
    for a in of("transaction") {
        match a.effect.as_str() {
            "created" => {
                deleted += c
                    .prepare_cached("DELETE FROM transactions WHERE id = ?1 AND kind <> 'opening'")?
                    .execute([&a.entity])?;
            }
            "converted" => separate(c, a, now)?,
            "verified" => {
                let account = a.key.split('|').next().unwrap_or_default();
                Sqlite(c).verify(&a.entity, account, false)?;
            }
            _ => {}
        }
    }
    for a in of("closing") {
        if let Some((account, date)) = a.key.split_once('|') {
            c.execute("DELETE FROM closings WHERE account_id = ?1 AND date = ?2", [account, date])?;
        }
    }
    let mut kept = vec![];
    for a in of("account").filter(|a| a.effect == "created") {
        let used = c
            .prepare_cached(
                "SELECT 1 FROM entries WHERE account_id = ?1 AND transaction_id <> ?1
                 UNION ALL SELECT 1 FROM schedules WHERE ?1 IN (account_id, to_account_id)
                 UNION ALL SELECT 1 FROM cdts WHERE account_id = ?1
                 UNION ALL SELECT 1 FROM assets WHERE account_id = ?1
                 UNION ALL SELECT 1 FROM goal_shares WHERE account_id = ?1",
            )?
            .exists([&a.entity])?;
        if used {
            kept.extend(name(c, "accounts", &a.entity)?);
        } else {
            c.execute("DELETE FROM transactions WHERE id = ?1", [&a.entity])?;
            c.execute("DELETE FROM accounts WHERE id = ?1", [&a.entity])?;
        }
    }
    for a in of("category").filter(|a| a.effect == "created") {
        let used = c
            .prepare_cached(
                "SELECT 1 FROM entries WHERE category_id = ?1
                 UNION ALL SELECT 1 FROM categories WHERE parent_id = ?1
                 UNION ALL SELECT 1 FROM schedules WHERE category_id = ?1
                 UNION ALL SELECT 1 FROM budgets WHERE category_id = ?1",
            )?
            .exists([&a.entity])?;
        if used {
            kept.extend(name(c, "categories", &a.entity)?);
        } else {
            c.execute("DELETE FROM categories WHERE id = ?1", [&a.entity])?;
        }
    }
    // Another import may have recognized a transaction that no longer exists: it must be able to bring it.
    c.execute(
        "DELETE FROM imported WHERE kind = 'transaction'
           AND NOT EXISTS (SELECT 1 FROM transactions WHERE id = entity_id)",
        [],
    )?;
    Ok(Undone { deleted, kept })
}

fn name(c: &Connection, table: &str, id: &str) -> ApiResult<Option<String>> {
    Ok(c.query_row(&format!("SELECT name FROM {table} WHERE id = ?1"), [id], |f| f.get(0))
        .optional()?)
}

/// Turns a transfer back into the expense or income it was before being joined.
fn separate(c: &Connection, a: &LogEntry, now: i64) -> ApiResult<()> {
    let account = a.key.split('|').next().unwrap_or_default();
    let change = c.execute(
        "UPDATE transactions SET kind = ?3, version = version + 1, updated_at = ?4,
                date = coalesce((SELECT date FROM entries WHERE transaction_id = ?1
                                  AND account_id <> ?2 AND role = 'main'), date)
         WHERE id = ?1 AND kind = 'transfer'",
        params![a.entity, account, a.detail, now],
    )?;
    if change > 0 {
        c.execute(
            "DELETE FROM entries WHERE transaction_id = ?1 AND account_id = ?2",
            [&a.entity, account],
        )?;
        c.execute("UPDATE entries SET date = NULL WHERE transaction_id = ?1", [&a.entity])?;
        Sqlite(c).verify(&a.entity, account, false)?;
    }
    Ok(())
}
