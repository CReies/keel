use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::web::JsonBody;
use crate::{AppState, accounts};
use axum::{
    Json,
    extract::{Path, Query},
};
use jiff::{ToSpan, civil::Date};
use keel_application::error::AppResult;
use keel_application::transactions::{self, Transaction};
use keel_domain::reconciliation::{Explanation, Record, explain};
use rusqlite::{Connection, params};
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;
use ts_rs::TS;

#[derive(Deserialize)]
pub struct ReconciliationQuery {
    date: Date,
    /// What the bank says, in cents. Without it only the status is returned.
    balance: Option<i64>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct Reconciliation {
    pub keel_balance: i64,
    /// Bank minus Keel.
    pub difference: Option<i64>,
    pub explanations: Vec<Explanation>,
    /// The transactions the explanations mention.
    pub transactions: Vec<Transaction>,
    /// Most recent closings first.
    pub closings: Vec<Closing>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct Closing {
    pub date: String,
    pub balance: i64,
    /// How much the balance of that date has moved since then.
    pub change: i64,
    /// What was touched after closing. Only if the balance changed.
    pub changed: Vec<Changed>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct Changed {
    pub id: String,
    pub date: String,
    pub description: String,
    pub deleted: bool,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct NewClosing {
    #[ts(type = "string")]
    pub date: Date,
    pub balance: i64,
}

pub fn balance_at(c: &Connection, account_id: &str, date: Date) -> ApiResult<i64> {
    Ok(c.prepare_cached(
        "SELECT coalesce(sum(p.amount), 0) FROM entries p
         JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
         WHERE p.account_id = ?1 AND coalesce(p.date, m.date) <= ?2",
    )?
    .query_row(params![account_id, date.to_string()], |f| f.get(0))?)
}

/// The transactions of an account since a date, plus those still unconfirmed.
pub fn records(c: &Connection, account_id: &str, from: Date) -> ApiResult<Vec<Record>> {
    let mut s = c.prepare_cached(
        "SELECT m.id, max(coalesce(p.date, m.date)) AS day, sum(p.amount) AS total,
                v.amount IS sum(p.amount) AS confirmed, max(p.role = 'gmf'), m.search_text
         FROM entries p
         JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
         LEFT JOIN verified v ON v.transaction_id = m.id AND v.account_id = p.account_id
         WHERE p.account_id = ?1 AND m.kind <> 'opening'
         GROUP BY m.id HAVING day >= ?2 OR NOT confirmed ORDER BY day, m.id",
    )?;
    let rows = s
        .query_map(params![account_id, from.to_string()], |f| {
            let day: String = f.get(1)?;
            Ok(Record {
                id: f.get(0)?,
                date: day.parse().map_err(|_| rusqlite::Error::InvalidQuery)?,
                amount: f.get(2)?,
                verified: f.get(3)?,
                has_gmf: f.get(4)?,
                text: f.get(5)?,
            })
        })?
        .collect::<Result<_, _>>()?;
    Ok(rows)
}

pub async fn show(
    e: AppState,
    Path(id): Path<String>,
    Query(q): Query<ReconciliationQuery>,
) -> ApiResult<Json<Reconciliation>> {
    let today = e.clock.today();
    e.db.read(move |c| {
        accounts::find(c, &id, today)?;
        let keel_balance = balance_at(c, &id, q.date)?;
        let difference = q.balance.map(|s| s - keel_balance);
        let mut explanations = vec![];
        if let Some(d) = difference.filter(|d| *d != 0) {
            let from = q
                .date
                .checked_sub(60.days())
                .map_err(|_| ApiError::Invalid(ErrorCode::InvalidDate))?;
            explanations = explain(d, q.date, &records(c, &id, from)?);
        }
        let ids: BTreeSet<&String> = explanations.iter().flat_map(|e| &e.ids).collect();
        let transactions =
            ids.into_iter().map(|i| transactions::find(&Sqlite(c), i)).collect::<AppResult<_>>()?;
        let closings = closings(c, &id)?;
        Ok(Json(Reconciliation { keel_balance, difference, explanations, transactions, closings }))
    })
    .await
}

fn closings(c: &Connection, account_id: &str) -> ApiResult<Vec<Closing>> {
    let mut s = c.prepare_cached(
        "SELECT date, balance, created_at FROM closings WHERE account_id = ?1
         ORDER BY date DESC LIMIT 12",
    )?;
    let rows: Vec<(String, i64, i64)> = s
        .query_map([account_id], |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?)))?
        .collect::<Result<_, _>>()?;
    let mut touched = c.prepare_cached(
        "SELECT DISTINCT m.id, m.date, m.description, m.deleted_at IS NOT NULL
         FROM transactions m JOIN entries p ON p.transaction_id = m.id
         WHERE p.account_id = ?1 AND m.updated_at > ?2
           AND (coalesce(p.date, m.date) <= ?3 OR m.created_at <= ?2)
         ORDER BY m.updated_at DESC LIMIT 10",
    )?;
    rows.into_iter()
        .map(|(date, balance, created)| {
            let day: Date = date.parse().map_err(|_| ApiError::Internal("date".into()))?;
            let change = balance_at(c, account_id, day)? - balance;
            let changed = if change == 0 {
                vec![]
            } else {
                touched
                    .query_map(params![account_id, created, date], |f| {
                        Ok(Changed {
                            id: f.get(0)?,
                            date: f.get(1)?,
                            description: f.get(2)?,
                            deleted: f.get(3)?,
                        })
                    })?
                    .collect::<Result<_, _>>()?
            };
            Ok(Closing { date, balance, change, changed })
        })
        .collect()
}

pub async fn close(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<NewClosing>,
) -> ApiResult<Json<accounts::Account>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    if d.date > today {
        return Err(ApiError::Invalid(ErrorCode::FutureClosing));
    }
    e.db.write(move |c| {
        accounts::find(c, &id, today)?;
        if !close_if_balanced(c, &id, d.date, d.balance, now)? {
            return Err(ApiError::Invalid(ErrorCode::DifferenceRemains));
        }
        Ok(Json(accounts::find(c, &id, today)?))
    })
    .await
}

/// Closes and confirms everything before it. Does nothing if the balance does not match.
pub fn close_if_balanced(
    c: &Connection,
    account_id: &str,
    date: Date,
    balance: i64,
    now: i64,
) -> ApiResult<bool> {
    if balance_at(c, account_id, date)? != balance {
        return Ok(false);
    }
    let day = date.to_string();
    c.prepare_cached(
        "INSERT INTO closings (account_id, date, balance, created_at) VALUES (?1, ?2, ?3, ?4)
         ON CONFLICT DO UPDATE SET balance = excluded.balance, created_at = excluded.created_at",
    )?
    .execute(params![account_id, day, balance, now])?;
    c.prepare_cached(
        "INSERT INTO verified (transaction_id, account_id, amount)
         SELECT m.id, p.account_id, sum(p.amount) FROM entries p
         JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
         WHERE p.account_id = ?1 AND coalesce(p.date, m.date) <= ?2 GROUP BY m.id
         ON CONFLICT DO UPDATE SET amount = excluded.amount",
    )?
    .execute(params![account_id, day])?;
    Ok(true)
}

/// Removes a closing. Transactions keep their confirmation.
pub async fn reopen(
    e: AppState,
    Path((id, date)): Path<(String, String)>,
) -> ApiResult<Json<accounts::Account>> {
    let today = e.clock.today();
    e.db.write(move |c| {
        c.execute("DELETE FROM closings WHERE account_id = ?1 AND date = ?2", [&id, &date])?;
        Ok(Json(accounts::find(c, &id, today)?))
    })
    .await
}
