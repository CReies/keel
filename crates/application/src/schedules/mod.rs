//! Subscriptions and scheduled payments, income and transfers.

pub mod occurrences;

use crate::categories;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::{check_date, check_id};
use crate::{Reading, Writing, accounts};
use jiff::{ToSpan, civil::Date};
use keel_domain::money::{Currency, MAX_AMOUNT, divide_rounding};
use keel_domain::schedules::{Agenda, increase};
use keel_domain::transactions::TransactionKind;
mod model;
pub use model::*;

fn invalid(code: ErrorCode) -> AppError {
    AppError::Invalid(code)
}

pub fn find(c: &dyn Reading, id: &str) -> AppResult<Stored> {
    c.schedules(Some(id))?.pop().ok_or(AppError::NotFound(ErrorCode::ScheduleNotFound))
}

/// The stored one, if nobody else changed it in the meantime.
fn unchanged(c: &dyn Reading, id: &str, version: i64) -> AppResult<Stored> {
    let s = find(c, id)?;
    if s.version == version { Ok(s) } else { Err(AppError::Conflict(ErrorCode::ScheduleChanged)) }
}

/// How long an increase stays in view.
const NEWS_DAYS: i32 = 30;

fn view(c: &dyn Reading, s: Stored, today: Date) -> AppResult<Schedule> {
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
        .collect::<AppResult<Vec<_>>>()?;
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

pub fn list(c: &dyn Reading, today: Date) -> AppResult<ScheduleList> {
    let schedules =
        c.schedules(None)?.into_iter().map(|s| view(c, s, today)).collect::<AppResult<Vec<_>>>()?;
    Ok(ScheduleList { totals: totals(&schedules), schedules })
}

pub fn show(c: &dyn Reading, id: String, today: Date) -> AppResult<ScheduleDetail> {
    let stored = find(c, &id)?;
    let prices = stored.prices.iter().rev().copied().collect();
    let history = c.occurrence_history(&id)?;
    Ok(ScheduleDetail { schedule: view(c, stored, today)?, prices, history })
}

mod changes;
pub use changes::*;
use changes::{check_amount, set_price};
mod ports;
pub use ports::*;
