//! Subscriptions and scheduled payments, income and transfers.

pub mod occurrences;

use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::transactions::{check_date, check_id};
use crate::web::JsonBody;
use crate::{AppState, accounts, categories};
use axum::{
    Json,
    extract::{Path, Query, State},
};
use jiff::{ToSpan, civil::Date};
use keel_core::money::{Currency, MAX_AMOUNT, divide_rounding};
use keel_core::schedule::{Agenda, Price, PriceIncrease, Recurrence, increase, price_on};
use keel_core::transaction::TransactionKind;
use occurrences::{Candidate, Issue, Mismatch};
use rusqlite::{Connection, params};
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum ScheduleStatus {
    Active,
    Paused,
    Cancelled,
}

impl ScheduleStatus {
    fn code(self) -> &'static str {
        match self {
            Self::Active => "active",
            Self::Paused => "paused",
            Self::Cancelled => "cancelled",
        }
    }

    fn from_code(code: &str) -> Option<Self> {
        [Self::Active, Self::Paused, Self::Cancelled].into_iter().find(|s| s.code() == code)
    }
}

#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export)]
pub struct ScheduleData {
    pub name: String,
    pub kind: TransactionKind,
    pub account_id: String,
    pub to_account_id: Option<String>,
    pub category_id: Option<String>,
    pub charges_gmf: bool,
    pub subscription: bool,
    /// Recorded on its day without asking.
    pub automatic: bool,
    pub recurrence: Recurrence,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct NewSchedule {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub amount: i64,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: ScheduleData,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct ScheduleEdit {
    pub version: i64,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: ScheduleData,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct PriceInput {
    pub version: i64,
    #[ts(type = "string")]
    pub from: Date,
    pub amount: i64,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct StatusInput {
    pub version: i64,
    pub status: ScheduleStatus,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Schedule {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub kind: TransactionKind,
    pub account_id: String,
    pub to_account_id: Option<String>,
    pub category_id: Option<String>,
    pub charges_gmf: bool,
    pub subscription: bool,
    pub automatic: bool,
    pub recurrence: Recurrence,
    pub status: ScheduleStatus,
    #[ts(type = "string | null")]
    pub stopped_from: Option<Date>,
    pub currency: Currency,
    /// It is charged to a credit card: it is paid later, with the card.
    pub on_card: bool,
    /// The price of the next date or, if there is none, the last one.
    pub amount: i64,
    /// Dates that arrived and wait for an answer.
    pub pending: Vec<PendingOccurrence>,
    pub next: Option<NextOccurrence>,
    /// Active, but with no dates left.
    pub finished: bool,
    /// Only if it is recent or yet to come.
    pub increase: Option<PriceIncrease>,
    pub mismatch: Option<Mismatch>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct NextOccurrence {
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct PendingOccurrence {
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    /// Why an automatic one was not recorded on its own.
    pub issue: Option<Issue>,
    /// A transaction that seems to be this one.
    pub candidate: Option<Candidate>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct ScheduleList {
    pub schedules: Vec<Schedule>,
    pub totals: Vec<ScheduleTotal>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum ScheduleGroup {
    Subscriptions,
    Payments,
    Income,
}

/// What the active ones add up to, spread over the year. Transfers are not counted.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct ScheduleTotal {
    pub group: ScheduleGroup,
    pub currency: Currency,
    pub count: usize,
    pub monthly: i64,
    pub yearly: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct ScheduleDetail {
    pub schedule: Schedule,
    /// From the most recent to the oldest.
    pub prices: Vec<Price>,
    pub history: Vec<PastOccurrence>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum OccurrenceStatus {
    Recorded,
    /// The transaction already existed.
    Linked,
    Skipped,
    /// It fell while it was paused.
    Paused,
    /// Its transaction was deleted afterwards.
    Deleted,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct PastOccurrence {
    #[ts(type = "string")]
    pub date: Date,
    pub status: OccurrenceStatus,
    pub transaction_id: Option<String>,
    /// What the transaction says today.
    pub amount: Option<i64>,
}

/// A schedule as it is stored.
pub struct Stored {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub kind: TransactionKind,
    pub account_id: String,
    pub to_account_id: Option<String>,
    pub category_id: Option<String>,
    pub charges_gmf: bool,
    pub subscription: bool,
    pub automatic_from: Option<Date>,
    pub recurrence: Recurrence,
    pub status: ScheduleStatus,
    pub stopped_from: Option<Date>,
    pub currency: Currency,
    pub on_card: bool,
    pub prices: Vec<Price>,
    pub resolved: BTreeSet<Date>,
}

impl Stored {
    pub fn agenda(&self) -> Agenda<'_> {
        Agenda {
            recurrence: &self.recurrence,
            resolved: &self.resolved,
            stopped_from: self.stopped_from,
        }
    }

    pub fn price(&self, date: Date) -> i64 {
        price_on(&self.prices, date).unwrap_or(0)
    }

    /// Nothing before this one can change anymore.
    pub fn last_resolved(&self) -> Option<Date> {
        self.resolved.last().copied()
    }
}

fn invalid(code: ErrorCode) -> ApiError {
    ApiError::Invalid(code)
}

fn internal(e: impl ToString) -> ApiError {
    ApiError::Internal(e.to_string())
}

pub fn stored_date(text: &str) -> ApiResult<Date> {
    text.parse().map_err(|_| internal(format!("stored date: {text}")))
}

/// All of them, or just one, by name.
pub fn load(c: &Connection, id: Option<&str>) -> ApiResult<Vec<Stored>> {
    let mut s = c.prepare_cached(
        "SELECT s.id, s.version, s.name, s.kind, s.account_id, s.to_account_id, s.category_id,
                s.charges_gmf, s.subscription, s.automatic_from, s.recurrence, s.status,
                s.stopped_from, a.currency, a.role = 'card'
         FROM schedules s JOIN accounts a ON a.id = s.account_id
         WHERE ?1 IS NULL OR s.id = ?1 ORDER BY s.name COLLATE NOCASE, s.id",
    )?;
    let mut prices = c.prepare_cached(
        "SELECT from_date, amount FROM schedule_prices WHERE schedule_id = ?1 ORDER BY from_date",
    )?;
    let mut resolved =
        c.prepare_cached("SELECT date FROM schedule_occurrences WHERE schedule_id = ?1")?;
    let mut rows = s.query([id])?;
    let mut list = vec![];
    while let Some(f) = rows.next()? {
        let id: String = f.get(0)?;
        let date = |i: usize| -> ApiResult<Option<Date>> {
            f.get::<_, Option<String>>(i)?.as_deref().map(stored_date).transpose()
        };
        let (kind, status) = (f.get::<_, String>(3)?, f.get::<_, String>(11)?);
        let currency: String = f.get(13)?;
        let prices = prices
            .query_map([&id], |x| Ok((x.get::<_, String>(0)?, x.get(1)?)))?
            .map(|r| {
                let (from, amount) = r?;
                Ok(Price { from: stored_date(&from)?, amount })
            })
            .collect::<ApiResult<_>>()?;
        let resolved = resolved
            .query_map([&id], |x| x.get::<_, String>(0))?
            .map(|r| stored_date(&r?))
            .collect::<ApiResult<_>>()?;
        list.push(Stored {
            version: f.get(1)?,
            name: f.get(2)?,
            kind: TransactionKind::from_code(&kind).ok_or_else(|| internal(&kind))?,
            account_id: f.get(4)?,
            to_account_id: f.get(5)?,
            category_id: f.get(6)?,
            charges_gmf: f.get(7)?,
            subscription: f.get(8)?,
            automatic_from: date(9)?,
            recurrence: serde_json::from_str(f.get_ref(10)?.as_str().map_err(internal)?)
                .map_err(internal)?,
            status: ScheduleStatus::from_code(&status).ok_or_else(|| internal(&status))?,
            stopped_from: date(12)?,
            currency: Currency::from_code(&currency).ok_or_else(|| internal(&currency))?,
            on_card: f.get(14)?,
            id,
            prices,
            resolved,
        });
    }
    Ok(list)
}

pub fn find(c: &Connection, id: &str) -> ApiResult<Stored> {
    load(c, Some(id))?.pop().ok_or(ApiError::NotFound(ErrorCode::ScheduleNotFound))
}

/// The stored one, if nobody else changed it in the meantime.
fn unchanged(c: &Connection, id: &str, version: i64) -> ApiResult<Stored> {
    let s = find(c, id)?;
    if s.version == version { Ok(s) } else { Err(ApiError::Conflict(ErrorCode::ScheduleChanged)) }
}

/// How long an increase stays in view.
const NEWS_DAYS: i32 = 30;

fn view(c: &Connection, s: Stored, today: Date) -> ApiResult<Schedule> {
    let pending = s
        .agenda()
        .pending(today)
        .into_iter()
        .map(|date| {
            let amount = s.price(date);
            let candidate = occurrences::candidate(c, &s, date, amount)?;
            let issue = match s.automatic_from {
                Some(_) => occurrences::issue(c, &s, date, candidate.is_some())?,
                None => None,
            };
            Ok(PendingOccurrence { date, amount, issue, candidate })
        })
        .collect::<ApiResult<Vec<_>>>()?;
    let next = s.agenda().next(today).map(|date| NextOccurrence { date, amount: s.price(date) });
    let since = today.saturating_sub(NEWS_DAYS.days());
    let is_live = s.status == ScheduleStatus::Active && next.is_some();
    let amount = next.as_ref().map(|n| n.amount).or(s.prices.last().map(|p| p.amount));
    Ok(Schedule {
        amount: amount.unwrap_or(0),
        finished: s.status == ScheduleStatus::Active && next.is_none(),
        increase: increase(&s.prices, since)
            .filter(|_| is_live && s.kind == TransactionKind::Expense),
        mismatch: occurrences::mismatch(c, &s)?,
        pending,
        next,
        id: s.id,
        version: s.version,
        name: s.name,
        kind: s.kind,
        account_id: s.account_id,
        to_account_id: s.to_account_id,
        category_id: s.category_id,
        charges_gmf: s.charges_gmf,
        subscription: s.subscription,
        automatic: s.automatic_from.is_some(),
        recurrence: s.recurrence,
        status: s.status,
        stopped_from: s.stopped_from,
        currency: s.currency,
        on_card: s.on_card,
    })
}

fn totals(list: &[Schedule]) -> Vec<ScheduleTotal> {
    let mut all: Vec<ScheduleTotal> = vec![];
    for s in list.iter().filter(|s| s.status == ScheduleStatus::Active && s.next.is_some()) {
        let group = match s.kind {
            TransactionKind::Income => ScheduleGroup::Income,
            TransactionKind::Expense if s.subscription => ScheduleGroup::Subscriptions,
            TransactionKind::Expense => ScheduleGroup::Payments,
            _ => continue,
        };
        let yearly = s.recurrence.yearly(s.amount);
        // What happens only once is not a monthly cost.
        if yearly == 0 {
            continue;
        }
        match all.iter_mut().find(|t| t.group == group && t.currency == s.currency) {
            Some(t) => {
                t.count += 1;
                t.yearly = t.yearly.saturating_add(yearly);
            }
            None => all.push(ScheduleTotal {
                group,
                currency: s.currency,
                count: 1,
                monthly: 0,
                yearly,
            }),
        }
    }
    for t in &mut all {
        t.monthly = i64::try_from(divide_rounding(t.yearly.into(), 12)).unwrap_or(i64::MAX);
    }
    all
}

pub async fn list(State(e): State<AppState>) -> ApiResult<Json<ScheduleList>> {
    let today = e.clock.today();
    e.db.read(move |c| {
        let schedules =
            load(c, None)?.into_iter().map(|s| view(c, s, today)).collect::<ApiResult<Vec<_>>>()?;
        Ok(Json(ScheduleList { totals: totals(&schedules), schedules }))
    })
    .await
}

pub async fn show(
    State(e): State<AppState>,
    Path(id): Path<String>,
) -> ApiResult<Json<ScheduleDetail>> {
    let today = e.clock.today();
    e.db.read(move |c| {
        let stored = find(c, &id)?;
        let prices = stored.prices.iter().rev().copied().collect();
        let history = occurrences::history(c, &id)?;
        Ok(Json(ScheduleDetail { schedule: view(c, stored, today)?, prices, history }))
    })
    .await
}

/// Records what is due today and answers with the result.
async fn refreshed(e: AppState, id: String) -> ApiResult<Json<ScheduleDetail>> {
    occurrences::catch_up(&e).await?;
    show(State(e), Path(id)).await
}

/// Checks the data and returns the currency of the schedule.
fn validate(c: &Connection, d: &ScheduleData) -> ApiResult<Currency> {
    let name = d.name.trim();
    if name.is_empty() || name.chars().count() > 60 {
        return Err(invalid(ErrorCode::NameLength));
    }
    if !d.recurrence.is_valid() {
        return Err(invalid(ErrorCode::InvalidRecurrence));
    }
    check_date(d.recurrence.start)?;
    let source = accounts::for_rules(c, &d.account_id)?;
    match (d.kind, &d.to_account_id) {
        (TransactionKind::Transfer, Some(target)) => {
            if *target == d.account_id {
                return Err(invalid(ErrorCode::SameAccount));
            }
            if accounts::for_rules(c, target)?.currency != source.currency {
                return Err(invalid(ErrorCode::ScheduleCurrency));
            }
            // What a card charges is already known, and changes every month.
            let card = c
                .prepare_cached("SELECT 1 FROM accounts WHERE id IN (?1, ?2) AND role = 'card'")?
                .exists([&d.account_id, target])?;
            if card {
                return Err(invalid(ErrorCode::CardPaymentScheduled));
            }
        }
        (TransactionKind::Transfer, None) => return Err(invalid(ErrorCode::MissingTarget)),
        (TransactionKind::Income | TransactionKind::Expense, None) => {}
        _ => return Err(invalid(ErrorCode::InvalidData)),
    }
    if let Some(category) = &d.category_id {
        categories::validate(c, category, d.kind)?;
    }
    Ok(source.currency)
}

fn check_amount(amount: i64) -> ApiResult<()> {
    match amount {
        ..=0 => Err(invalid(ErrorCode::AmountNotPositive)),
        a if a > MAX_AMOUNT => Err(invalid(ErrorCode::AmountTooLarge)),
        _ => Ok(()),
    }
}

pub async fn create(
    State(e): State<AppState>,
    JsonBody(mut d): JsonBody<NewSchedule>,
) -> ApiResult<Json<ScheduleDetail>> {
    d.id = check_id(&d.id)?;
    let (today, now, id) = (e.clock.today(), e.clock.seconds(), d.id.clone());
    e.db.write(move |c| {
        if c.prepare_cached("SELECT 1 FROM schedules WHERE id = ?1")?.exists([&d.id])? {
            return Ok(());
        }
        let r = &d.data.recurrence;
        validate(c, &d.data)?;
        check_amount(d.amount)?;
        if r.start < today {
            return Err(invalid(ErrorCode::ScheduleStart));
        }
        c.execute(
            "INSERT INTO schedules (id, name, kind, account_id, to_account_id, category_id,
               charges_gmf, subscription, automatic_from, recurrence, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)",
            params![
                d.id,
                d.data.name.trim(),
                d.data.kind.code(),
                d.data.account_id,
                d.data.to_account_id,
                d.data.category_id,
                d.data.charges_gmf,
                d.data.subscription && d.data.kind == TransactionKind::Expense,
                d.data.automatic.then(|| today.to_string()),
                serde_json::to_string(r).map_err(internal)?,
                now
            ],
        )?;
        c.execute(
            "INSERT INTO schedule_prices VALUES (?1, ?2, ?3)",
            params![d.id, r.start.to_string(), d.amount],
        )?;
        Ok(())
    })
    .await?;
    refreshed(e, id).await
}

/// Changes what comes next. What was already recorded is not touched.
pub async fn edit(
    State(e): State<AppState>,
    Path(id): Path<String>,
    JsonBody(ScheduleEdit { version, data: d }): JsonBody<ScheduleEdit>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, edited) = (e.clock.today(), id.clone());
    e.db.write(move |c| {
        let s = unchanged(c, &id, version)?;
        if validate(c, &d)? != s.currency {
            return Err(invalid(ErrorCode::ScheduleCurrency));
        }
        if d.kind != s.kind {
            return Err(invalid(ErrorCode::InvalidData));
        }
        if !d.recurrence.same_dates(&s.recurrence) {
            // A new start never goes back over what is resolved, nor invents overdue dates.
            let earliest = s.agenda().open().next().map_or(today, |first| first.min(today));
            let start = d.recurrence.start;
            if start < earliest || s.last_resolved().is_some_and(|last| start <= last) {
                return Err(invalid(ErrorCode::ScheduleStart));
            }
        }
        // Turning it on does not record what was already waiting for an answer.
        let automatic_from = d.automatic.then(|| s.automatic_from.unwrap_or(today).to_string());
        c.execute(
            "UPDATE schedules SET name = ?2, account_id = ?3, to_account_id = ?4, category_id = ?5,
               charges_gmf = ?6, subscription = ?7, automatic_from = ?8, recurrence = ?9,
               version = version + 1 WHERE id = ?1",
            params![
                id,
                d.name.trim(),
                d.account_id,
                d.to_account_id,
                d.category_id,
                d.charges_gmf,
                d.subscription && d.kind == TransactionKind::Expense,
                automatic_from,
                serde_json::to_string(&d.recurrence).map_err(internal)?
            ],
        )?;
        Ok(())
    })
    .await?;
    refreshed(e, edited).await
}

pub async fn change_price(
    State(e): State<AppState>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<PriceInput>,
) -> ApiResult<Json<ScheduleDetail>> {
    let edited = id.clone();
    e.db.write(move |c| {
        let s = unchanged(c, &id, d.version)?;
        check_amount(d.amount)?;
        check_date(d.from)?;
        if s.last_resolved().is_some_and(|last| d.from <= last) {
            return Err(invalid(ErrorCode::PriceDateTaken));
        }
        set_price(c, &s, d.from, d.amount)
    })
    .await?;
    refreshed(e, edited).await
}

/// From that date on. It replaces the changes that were planned for later.
fn set_price(c: &Connection, s: &Stored, from: Date, amount: i64) -> ApiResult<()> {
    c.execute(
        "DELETE FROM schedule_prices WHERE schedule_id = ?1 AND from_date >= ?2",
        params![s.id, from.to_string()],
    )?;
    let before = s.prices.iter().rfind(|p| p.from < from).map(|p| p.amount);
    if before != Some(amount) {
        c.execute(
            "INSERT INTO schedule_prices VALUES (?1, ?2, ?3)",
            params![s.id, from.to_string(), amount],
        )?;
    }
    c.execute("UPDATE schedules SET version = version + 1 WHERE id = ?1", [&s.id])?;
    Ok(())
}

pub async fn change_status(
    State(e): State<AppState>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<StatusInput>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, now, edited) = (e.clock.today(), e.clock.seconds(), id.clone());
    e.db.write(move |c| {
        let s = find(c, &id)?;
        if s.status == d.status {
            return Ok(());
        }
        if s.version != d.version {
            return Err(ApiError::Conflict(ErrorCode::ScheduleChanged));
        }
        let stopped_from = if d.status == ScheduleStatus::Active {
            // What fell in between stays as paused: it is never charged later.
            let from = s.stopped_from.unwrap_or(today);
            let whole = Agenda { stopped_from: None, ..s.agenda() };
            for date in whole.open().skip_while(|x| *x < from).take_while(|x| *x < today) {
                occurrences::resolve_as(c, &s.id, date, "paused", None, now)?;
            }
            None
        } else {
            Some(s.stopped_from.unwrap_or(today).to_string())
        };
        c.execute(
            "UPDATE schedules SET status = ?2, stopped_from = ?3, version = version + 1
             WHERE id = ?1",
            params![id, d.status.code(), stopped_from],
        )?;
        Ok(())
    })
    .await?;
    refreshed(e, edited).await
}

#[derive(Deserialize)]
pub struct Version {
    version: i64,
}

/// Only for one created by mistake: with something recorded it is cancelled instead.
pub async fn delete(
    State(e): State<AppState>,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    e.db.write(move |c| {
        let s = unchanged(c, &id, v.version)?;
        let used = c
            .prepare_cached(
                "SELECT 1 FROM schedule_occurrences
                 WHERE schedule_id = ?1 AND transaction_id IS NOT NULL",
            )?
            .exists([&s.id])?;
        if used {
            return Err(invalid(ErrorCode::ScheduleHasHistory));
        }
        c.execute("DELETE FROM schedules WHERE id = ?1", [&s.id])?;
        Ok(Json(()))
    })
    .await
}
