use crate::AppState;
use crate::accounts;
use crate::error::{ApiError, ApiResult, ErrorCode, is_duplicate};
use crate::prices::stored_date;
use crate::sqlite::Sqlite;
use crate::web::JsonBody;
use axum::{
    Json,
    extract::{Path, Query},
};
use jiff::civil::Date;
use keel_application::input::{check_date, check_id, check_name};

use keel_application::transactions::{self, TransactionInput};
use keel_domain::goals::Share;

use keel_application::goals::{
    self, Goal, GoalClosingInput, GoalData, GoalEdit, GoalKind, GoalReads, GoalShare,
    GoalSharesInput, NewGoal, Purchase, Stored, fits, holds_money,
};
use keel_domain::money::MAX_AMOUNT;
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, OptionalExtension, params};
use serde::Deserialize;

fn invalid(code: ErrorCode) -> ApiError {
    ApiError::Invalid(code)
}

fn stored(c: &Connection, id: &str) -> ApiResult<Stored> {
    let mut all = Sqlite(c).goals()?.into_iter();
    all.find(|g| g.id == id).ok_or(ApiError::NotFound(ErrorCode::GoalNotFound))
}

/// Open, and as the device last saw it.
fn unchanged(c: &Connection, id: &str, version: i64) -> ApiResult<Stored> {
    let g = stored(c, id)?;
    if g.closed_on.is_some() {
        return Err(ApiError::Conflict(ErrorCode::GoalClosed));
    }
    if g.version == version { Ok(g) } else { Err(ApiError::Conflict(ErrorCode::GoalChanged)) }
}

fn check(d: &GoalData) -> ApiResult<String> {
    let name = check_name(&d.name)?;
    if let Some(date) = d.deadline {
        check_date(date)?;
    }
    let months_fit = match d.kind {
        GoalKind::Emergency => d.months.is_some_and(|m| (1..=60).contains(&m)),
        GoalKind::Saving => d.months.is_none(),
    };
    if d.target <= 0 || d.target > MAX_AMOUNT || !months_fit {
        return Err(invalid(ErrorCode::InvalidGoal));
    }
    Ok(name)
}

/// More than these are no longer stops.
const MAX_MILESTONES: usize = 12;

/// Replaces the milestones, if they come. Those that no longer fit before the target leave.
fn save_milestones(c: &Connection, id: &str, d: &GoalData, before: &[i64]) -> ApiResult<()> {
    let end = d.months.unwrap_or(d.target);
    let list = match &d.milestones {
        Some(list) => {
            if list.len() > MAX_MILESTONES || list.iter().any(|v| !(1..end).contains(v)) {
                return Err(invalid(ErrorCode::InvalidGoal));
            }
            list.as_slice()
        }
        None => before,
    };
    c.execute("DELETE FROM goal_milestones WHERE goal_id = ?1", [id])?;
    let mut s = c.prepare_cached("INSERT OR IGNORE INTO goal_milestones VALUES (?1, ?2)")?;
    for value in list.iter().filter(|v| **v < end) {
        s.execute(params![id, value])?;
    }
    Ok(())
}

fn kind_code(kind: GoalKind) -> &'static str {
    match kind {
        GoalKind::Saving => "saving",
        GoalKind::Emergency => "emergency",
    }
}

/// There is a single emergency fund open in each currency.
fn save(r: rusqlite::Result<usize>) -> ApiResult<()> {
    match r {
        Ok(_) => Ok(()),
        Err(e) if is_duplicate(&e) => Err(ApiError::Conflict(ErrorCode::EmergencyFundExists)),
        Err(e) => Err(e.into()),
    }
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewGoal>) -> ApiResult<Json<Goal>> {
    let id = check_id(&d.id)?;
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        if !c.prepare_cached("SELECT 1 FROM goals WHERE id = ?1")?.exists([&id])? {
            let name = check(&d.data)?;
            save(c.execute(
                "INSERT INTO goals (id, name, kind, currency, target, months, deadline, created_at)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)",
                params![
                    id,
                    name,
                    kind_code(d.data.kind),
                    d.currency.code(),
                    d.data.target,
                    d.data.months,
                    d.data.deadline.map(|x| x.to_string()),
                    now
                ],
            ))?;
            save_milestones(c, &id, &d.data, &[])?;
        }
        Ok(Json(goals::one(&Sqlite(c), &id, today)?))
    })
    .await
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(GoalEdit { version, data: d }): JsonBody<GoalEdit>,
) -> ApiResult<Json<Goal>> {
    let today = e.clock.today();
    e.db.write(move |c| {
        let before = unchanged(c, &id, version)?;
        let name = check(&d)?;
        save(c.execute(
            "UPDATE goals SET name = ?2, kind = ?3, target = ?4, months = ?5, deadline = ?6,
               version = version + 1 WHERE id = ?1",
            params![
                id,
                name,
                kind_code(d.kind),
                d.target,
                d.months,
                d.deadline.map(|x| x.to_string())
            ],
        ))?;
        // Months and amounts are not the same thing.
        let kept = if before.kind == d.kind { before.milestones.as_slice() } else { &[] };
        save_milestones(c, &id, &d, kept)?;
        Ok(Json(goals::one(&Sqlite(c), &id, today)?))
    })
    .await
}

/// Says where the money of a goal is. An account that does not have enough without a goal rejects
/// it, unless it is asked for less than before: what is short can always be lowered.
pub async fn share_out(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<GoalSharesInput>,
) -> ApiResult<Json<Goal>> {
    let today = e.clock.today();
    e.db.write(move |c| {
        let goal = unchanged(c, &id, d.version)?;
        let all = Sqlite(c).goals()?;
        for (i, s) in d.shares.iter().enumerate() {
            if !s.share.is_valid() || d.shares[..i].iter().any(|x| x.account_id == s.account_id) {
                return Err(invalid(ErrorCode::InvalidGoal));
            }
            let account = accounts::find(c, &s.account_id, today)?;
            if !holds_money(&account) || account.currency != goal.currency {
                return Err(invalid(ErrorCode::InvalidGoal));
            }
            let before = goal.shares.iter().find(|x| x.account_id == s.account_id);
            let lowers = before.is_some_and(|b| match (b.share, s.share) {
                (Share::Amount { amount: old }, Share::Amount { amount }) => amount <= old,
                (Share::Percent { percent: old }, Share::Percent { percent }) => percent <= old,
                // Another way of asking for it may grow later: it has to fit.
                _ => false,
            });
            if !lowers && !fits(&all, &id, &account, s.share)? {
                return Err(invalid(ErrorCode::GoalOverAssigned { account: account.name }));
            }
        }
        c.execute("DELETE FROM goal_shares WHERE goal_id = ?1", [&id])?;
        for s in &d.shares {
            insert_share(c, &id, s)?;
        }
        c.execute("UPDATE goals SET version = version + 1 WHERE id = ?1", [&id])?;
        Ok(Json(goals::one(&Sqlite(c), &id, today)?))
    })
    .await
}

fn insert_share(c: &Connection, id: &str, s: &GoalShare) -> ApiResult<()> {
    let (amount, percent) = match s.share {
        Share::Amount { amount } => (Some(amount), None),
        Share::Percent { percent } => (None, Some(percent.to_string())),
    };
    c.execute(
        "INSERT INTO goal_shares VALUES (?1, ?2, ?3, ?4)",
        params![id, s.account_id, amount, percent],
    )?;
    Ok(())
}

/// The account no longer holds money for any goal.
pub fn release(c: &Connection, account: &str) -> ApiResult<()> {
    c.execute(
        "UPDATE goals SET version = version + 1
         WHERE id IN (SELECT goal_id FROM goal_shares WHERE account_id = ?1)",
        [account],
    )?;
    c.execute("DELETE FROM goal_shares WHERE account_id = ?1", [account])?;
    Ok(())
}

/// Ends a goal, with what was bought or without buying anything. Its money is free again: what was
/// spent already left the account it was paid from.
pub async fn close(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<GoalClosingInput>,
) -> ApiResult<Json<Goal>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let goal = stored(c, &id)?;
        let purchase_id = match &d.purchase {
            Some(Purchase::New { transaction }) => Some(check_id(&transaction.id)?),
            Some(Purchase::Existing { transaction_id }) => Some(transaction_id.clone()),
            None => None,
        };
        if goal.closed_on.is_some() {
            // Closing it twice, or from two devices, is the same as once.
            return if goal.transaction_id == purchase_id {
                Ok(Json(goals::one(&Sqlite(c), &id, today)?))
            } else {
                Err(ApiError::Conflict(ErrorCode::GoalClosed))
            };
        }
        let saved = goals::one(&Sqlite(c), &id, today)?.saved;
        let recorded = matches!(d.purchase, Some(Purchase::New { .. }));
        let mut date = d.date;
        if let Some(Purchase::New { transaction }) = d.purchase {
            let input =
                TransactionInput { id: purchase_id.clone().unwrap_or_default(), ..*transaction };
            if input.kind != TransactionKind::Expense || input.amount <= 0 {
                return Err(invalid(ErrorCode::TransactionDoesNotMatch));
            }
            transactions::record(&Sqlite(c), &input, now)?;
        }
        if let Some(tx) = &purchase_id {
            let row: Option<(String, String)> = c
                .prepare_cached(
                    "SELECT m.date, a.currency FROM transactions m
                     JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
                     JOIN accounts a ON a.id = p.account_id
                     WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = 'expense' LIMIT 1",
                )?
                .query_row([tx], |f| Ok((f.get(0)?, f.get(1)?)))
                .optional()?;
            let (day, currency) = row.ok_or(invalid(ErrorCode::TransactionDoesNotMatch))?;
            if currency != goal.currency.code() {
                return Err(invalid(ErrorCode::TransactionDoesNotMatch));
            }
            date = stored_date(&day)?;
        }
        check_date(date)?;
        if date > today {
            return Err(invalid(ErrorCode::FutureDate));
        }
        c.execute(
            "UPDATE goals SET closed_on = ?2, closed_amount = ?3, transaction_id = ?4,
               recorded = ?5, version = version + 1 WHERE id = ?1",
            params![id, date.to_string(), saved, purchase_id, recorded],
        )?;
        Ok(Json(goals::one(&Sqlite(c), &id, today)?))
    })
    .await
}

/// Opens it again and takes back the purchase it recorded. If another goal already took the money
/// of one of its accounts, that place is left out: nothing is assigned twice.
pub async fn reopen(e: AppState, Path(id): Path<String>) -> ApiResult<Json<Goal>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let goal = stored(c, &id)?;
        if goal.closed_on.is_none() {
            return Ok(Json(goals::one(&Sqlite(c), &id, today)?));
        }
        if let (true, Some(tx)) = (goal.recorded, &goal.transaction_id) {
            c.execute(
                "UPDATE transactions SET deleted_at = ?2, updated_at = ?2, version = version + 1
                 WHERE id = ?1 AND deleted_at IS NULL",
                params![tx, now],
            )?;
        }
        save(c.execute(
            "UPDATE goals SET closed_on = NULL, closed_amount = NULL, transaction_id = NULL,
               recorded = 0, version = version + 1 WHERE id = ?1",
            [&id],
        ))?;
        let all = Sqlite(c).goals()?;
        for s in &goal.shares {
            let account = accounts::find(c, &s.account_id, today)?;
            if !fits(&all, &id, &account, s.share)? {
                c.execute(
                    "DELETE FROM goal_shares WHERE goal_id = ?1 AND account_id = ?2",
                    [&id, &s.account_id],
                )?;
            }
        }
        Ok(Json(goals::one(&Sqlite(c), &id, today)?))
    })
    .await
}

#[derive(Deserialize)]
pub struct Version {
    version: i64,
}

/// Its money stays in the accounts, and so does what was bought.
pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    e.db.write(move |c| {
        if stored(c, &id)?.version != v.version {
            return Err(ApiError::Conflict(ErrorCode::GoalChanged));
        }
        c.execute("DELETE FROM goals WHERE id = ?1", [&id])?;
        Ok(Json(()))
    })
    .await
}
