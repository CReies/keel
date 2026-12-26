//! What the money is for. A goal takes part of what its accounts are worth, without moving it, and
//! no account hands out more than it has.

use crate::AppState;
use crate::accounts::{self, Account, AccountKind};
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
use keel_application::summary;
use keel_application::transactions::{self, TransactionInput};
use keel_domain::goals::{Share, hand_out, monthly_saving, months_covered};
use keel_domain::money::rate::Rate;
use keel_domain::money::{Currency, MAX_AMOUNT, divide_rounding, sum};
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum GoalKind {
    Saving,
    /// Some months of expenses.
    Emergency,
}

#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export)]
pub struct GoalData {
    pub name: String,
    pub kind: GoalKind,
    pub target: i64,
    /// Of expenses that the target covers. Only for an emergency fund.
    pub months: Option<i64>,
    #[ts(type = "string | null")]
    pub deadline: Option<Date>,
    /// The stops before the target: months in an emergency fund, an amount in any other. Without
    /// them, they stay as they were.
    #[serde(default)]
    pub milestones: Option<Vec<i64>>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct NewGoal {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub currency: Currency,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: GoalData,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct GoalEdit {
    pub version: i64,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: GoalData,
}

#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export)]
pub struct GoalShare {
    pub account_id: String,
    pub share: Share,
}

/// Where the money of a goal is. It replaces what there was.
#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct GoalSharesInput {
    pub version: i64,
    pub shares: Vec<GoalShare>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct GoalClosingInput {
    /// If nothing was bought. A purchase has its own.
    #[ts(type = "string")]
    pub date: Date,
    pub purchase: Option<Purchase>,
}

#[derive(Debug, Deserialize, TS)]
#[serde(tag = "source", rename_all = "lowercase")]
#[ts(export)]
pub enum Purchase {
    New {
        transaction: Box<TransactionInput>,
    },
    /// An expense that is already recorded.
    Existing {
        transaction_id: String,
    },
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct GoalPlace {
    pub account_id: String,
    pub share: Share,
    /// What it asks for, and what the account has for it.
    pub wanted: i64,
    pub covered: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct GoalClosing {
    #[ts(type = "string")]
    pub date: Date,
    /// What it had.
    pub amount: i64,
    pub transaction_id: Option<String>,
    /// What the purchase cost.
    pub spent: Option<i64>,
}

/// A stop before the target.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Milestone {
    /// Of expenses. Only in an emergency fund.
    pub months: Option<i64>,
    pub amount: i64,
    pub reached: bool,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Goal {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub kind: GoalKind,
    pub currency: Currency,
    pub target: i64,
    pub months: Option<i64>,
    #[ts(type = "string | null")]
    pub deadline: Option<Date>,
    /// From the smallest. The target is not one of them.
    pub milestones: Vec<Milestone>,
    pub places: Vec<GoalPlace>,
    /// What its accounts really have for it.
    pub saved: i64,
    pub missing: i64,
    /// What it asks its accounts for and they do not have.
    pub short: i64,
    /// To arrive on time. Only with a date.
    pub monthly: Option<i64>,
    /// How long an emergency fund lasts with the expenses of late, in tenths of a month.
    pub covers: Option<i64>,
    pub closing: Option<GoalClosing>,
}

/// An account that can hold the money of goals.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct GoalAccount {
    pub account_id: String,
    pub name: String,
    pub currency: Currency,
    /// Zero if it is negative.
    pub value: i64,
    pub assigned: i64,
    /// Without a goal.
    pub free: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct GoalTotal {
    pub currency: Currency,
    pub assigned: i64,
    pub free: i64,
    /// Average of the last complete months. Empty if there are none.
    pub monthly_expenses: Option<i64>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct GoalList {
    /// In the order in which they take from their accounts.
    pub goals: Vec<Goal>,
    pub closed: Vec<Goal>,
    pub accounts: Vec<GoalAccount>,
    pub totals: Vec<GoalTotal>,
}

struct Stored {
    id: String,
    version: i64,
    name: String,
    kind: GoalKind,
    currency: Currency,
    target: i64,
    months: Option<i64>,
    deadline: Option<Date>,
    closed_on: Option<Date>,
    closed_amount: Option<i64>,
    transaction_id: Option<String>,
    recorded: bool,
    shares: Vec<GoalShare>,
    milestones: Vec<i64>,
}

fn invalid(code: ErrorCode) -> ApiError {
    ApiError::Invalid(code)
}

fn internal(e: impl ToString) -> ApiError {
    ApiError::Internal(e.to_string())
}

/// The emergency fund takes first, then what has the nearest date, then the oldest.
const ORDER: &str = "kind <> 'emergency', deadline IS NULL, deadline, created_at, id";

fn load(c: &Connection) -> ApiResult<Vec<Stored>> {
    let mut shares = c.prepare_cached(
        "SELECT account_id, amount, percent FROM goal_shares WHERE goal_id = ?1 ORDER BY account_id",
    )?;
    let mut milestones =
        c.prepare_cached("SELECT value FROM goal_milestones WHERE goal_id = ?1 ORDER BY value")?;
    let mut s = c.prepare_cached(&format!(
        "SELECT id, version, name, kind, currency, target, months, deadline, closed_on,
                closed_amount, transaction_id, recorded FROM goals ORDER BY {ORDER}"
    ))?;
    let mut rows = s.query([])?;
    let mut list = vec![];
    while let Some(f) = rows.next()? {
        let id: String = f.get(0)?;
        let date = |i: usize| -> ApiResult<Option<Date>> {
            f.get::<_, Option<String>>(i)?.as_deref().map(stored_date).transpose()
        };
        let currency: String = f.get(4)?;
        let mut own = vec![];
        let mut found = shares.query([&id])?;
        while let Some(x) = found.next()? {
            let share = match (x.get::<_, Option<i64>>(1)?, x.get::<_, Option<String>>(2)?) {
                (Some(amount), _) => Share::Amount { amount },
                (None, percent) => Share::Percent {
                    percent: percent
                        .as_deref()
                        .and_then(Rate::parse)
                        .ok_or_else(|| internal("stored percentage"))?,
                },
            };
            own.push(GoalShare { account_id: x.get(0)?, share });
        }
        list.push(Stored {
            version: f.get(1)?,
            name: f.get(2)?,
            kind: if f.get_ref(3)?.as_str().map_err(internal)? == "emergency" {
                GoalKind::Emergency
            } else {
                GoalKind::Saving
            },
            currency: Currency::from_code(&currency).ok_or_else(|| internal(&currency))?,
            target: f.get(5)?,
            months: f.get(6)?,
            deadline: date(7)?,
            closed_on: date(8)?,
            closed_amount: f.get(9)?,
            transaction_id: f.get(10)?,
            recorded: f.get(11)?,
            shares: own,
            milestones: milestones.query_map([&id], |x| x.get(0))?.collect::<Result<_, _>>()?,
            id,
        });
    }
    Ok(list)
}

/// Debts have no money to set aside, and what others owe is not there yet.
fn holds_money(a: &Account) -> bool {
    !a.archived && !matches!(a.kind, AccountKind::Card | AccountKind::Loan)
}

pub fn build(c: &Connection, today: Date) -> ApiResult<GoalList> {
    let (open, closed): (Vec<_>, Vec<_>) =
        load(c)?.into_iter().partition(|g| g.closed_on.is_none());
    let all = accounts::all(c, today)?;
    let mut places: Vec<Vec<GoalPlace>> = open.iter().map(|_| vec![]).collect();
    let mut holders = vec![];
    for a in all.iter().filter(|a| holds_money(a)) {
        let value = a.value.max(0);
        let asking = || {
            open.iter().enumerate().flat_map(|(i, g)| {
                g.shares.iter().filter(|s| s.account_id == a.id).map(move |s| (i, s.share))
            })
        };
        let covered = hand_out(value, asking().map(|(_, share)| share));
        let assigned = sum(covered.iter().copied())?;
        for ((i, share), covered) in asking().zip(covered) {
            let account_id = a.id.clone();
            places[i].push(GoalPlace { account_id, share, wanted: share.wanted(value), covered });
        }
        holders.push(GoalAccount {
            account_id: a.id.clone(),
            name: a.name.clone(),
            currency: a.currency,
            value,
            assigned,
            free: value - assigned,
        });
    }
    let expenses = summary::averages(&Sqlite(c), today)?;
    let mut totals: Vec<GoalTotal> = vec![];
    for a in &holders {
        match totals.iter_mut().find(|t| t.currency == a.currency) {
            Some(t) => {
                t.assigned = sum([t.assigned, a.assigned])?;
                t.free = sum([t.free, a.free])?;
            }
            None => totals.push(GoalTotal {
                currency: a.currency,
                assigned: a.assigned,
                free: a.free,
                monthly_expenses: summary::total_average(&expenses, a.currency),
            }),
        }
    }
    totals.sort_by_key(|t| t.currency != Currency::Cop);
    let goals = open
        .into_iter()
        .zip(places)
        .map(|(g, places)| {
            let average = summary::total_average(&expenses, g.currency);
            view(c, g, places, average, today)
        })
        .collect::<ApiResult<_>>()?;
    let mut closed = closed
        .into_iter()
        .map(|g| view(c, g, vec![], None, today))
        .collect::<ApiResult<Vec<_>>>()?;
    closed.sort_by_key(|g| std::cmp::Reverse(g.closing.as_ref().map(|x| x.date)));
    Ok(GoalList { goals, closed, accounts: holders, totals })
}

fn view(
    c: &Connection,
    g: Stored,
    places: Vec<GoalPlace>,
    monthly_expenses: Option<i64>,
    today: Date,
) -> ApiResult<Goal> {
    let saved = sum(places.iter().map(|p| p.covered))?;
    let wanted = sum(places.iter().map(|p| p.wanted))?;
    let missing = (g.target - saved).max(0);
    let closing = match (g.closed_on, g.closed_amount) {
        (Some(date), Some(amount)) => {
            let purchase = g.transaction_id.map(|id| cost(c, &id).map(|cost| (id, cost)));
            let (transaction_id, spent) = match purchase.transpose()? {
                Some((id, Some(cost))) => (Some(id), Some(cost)),
                // It was deleted afterwards.
                _ => (None, None),
            };
            Some(GoalClosing { date, amount, transaction_id, spent })
        }
        _ => None,
    };
    let milestones = g.milestones.iter().map(|value| {
        // The part of the target that those months are, also if it was written by hand.
        let amount = g.months.map_or(*value, |months| {
            let whole = i128::from(g.target) * i128::from(*value);
            i64::try_from(divide_rounding(whole, i128::from(months))).unwrap_or(g.target)
        });
        let had = g.closed_amount.unwrap_or(saved);
        Milestone { months: g.months.map(|_| *value), amount, reached: had >= amount }
    });
    Ok(Goal {
        milestones: milestones.collect(),
        saved,
        missing,
        short: wanted - saved,
        monthly: g.deadline.map(|d| monthly_saving(missing, today, d)),
        covers: (g.kind == GoalKind::Emergency)
            .then(|| months_covered(saved, monthly_expenses?))
            .flatten(),
        id: g.id,
        version: g.version,
        name: g.name,
        kind: g.kind,
        currency: g.currency,
        target: g.target,
        months: g.months,
        deadline: g.deadline,
        places,
        closing,
    })
}

/// What an expense cost, if it is still there.
fn cost(c: &Connection, id: &str) -> ApiResult<Option<i64>> {
    Ok(c.prepare_cached(
        "SELECT -sum(p.amount) FROM transactions m JOIN entries p ON p.transaction_id = m.id
         WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = 'expense' AND p.role = 'main'",
    )?
    .query_row([id], |f| f.get(0))?)
}

fn one(c: &Connection, id: &str, today: Date) -> ApiResult<Goal> {
    let GoalList { goals, closed, .. } = build(c, today)?;
    let mut all = goals.into_iter().chain(closed);
    all.find(|g| g.id == id).ok_or(ApiError::NotFound(ErrorCode::GoalNotFound))
}

fn stored(c: &Connection, id: &str) -> ApiResult<Stored> {
    let mut all = load(c)?.into_iter();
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

pub async fn list(e: AppState) -> ApiResult<Json<GoalList>> {
    let today = e.clock.today();
    e.db.read(move |c| Ok(Json(build(c, today)?))).await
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
        Ok(Json(one(c, &id, today)?))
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
        Ok(Json(one(c, &id, today)?))
    })
    .await
}

/// Whether an account has enough for a share, next to what the other goals ask for.
fn fits(all: &[Stored], id: &str, account: &Account, share: Share) -> ApiResult<bool> {
    let value = account.value.max(0);
    let others = all.iter().filter(|g| g.id != id && g.closed_on.is_none());
    let mut asking: Vec<Share> = others
        .flat_map(|g| &g.shares)
        .filter(|s| s.account_id == account.id)
        .map(|s| s.share)
        .collect();
    asking.push(share);
    let percents = asking.iter().filter_map(|s| match s {
        Share::Percent { percent } => Some(*percent),
        Share::Amount { .. } => None,
    });
    let whole = Rate::exceed_whole(percents);
    Ok(!whole && sum(asking.iter().map(|s| s.wanted(value)))? <= value)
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
        let all = load(c)?;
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
        Ok(Json(one(c, &id, today)?))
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
                Ok(Json(one(c, &id, today)?))
            } else {
                Err(ApiError::Conflict(ErrorCode::GoalClosed))
            };
        }
        let saved = one(c, &id, today)?.saved;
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
        Ok(Json(one(c, &id, today)?))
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
            return Ok(Json(one(c, &id, today)?));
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
        let all = load(c)?;
        for s in &goal.shares {
            let account = accounts::find(c, &s.account_id, today)?;
            if !fits(&all, &id, &account, s.share)? {
                c.execute(
                    "DELETE FROM goal_shares WHERE goal_id = ?1 AND account_id = ?2",
                    [&id, &s.account_id],
                )?;
            }
        }
        Ok(Json(one(c, &id, today)?))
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
