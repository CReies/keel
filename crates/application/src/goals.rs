//! What the money is for. A goal takes part of what its accounts are worth, without moving it, and
//! no account hands out more than it has.

mod changes;
mod closing;
mod dto;
mod ports;
pub use changes::{create, delete, edit, share_out};
pub use closing::{close, reopen};
pub use dto::*;
pub use ports::*;

use crate::accounts::{self, Account, AccountBalances, AccountKind};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::region::RegionReads;
use crate::summary::{self, SummaryReads};
use jiff::civil::Date;
use keel_domain::goals::{Share, hand_out, monthly_saving, months_covered};
use keel_domain::money::{divide_rounding, rate::Rate, sum};

/// Debts have no money to set aside, and what others owe is not there yet.
fn holds_money(a: &Account) -> bool {
    !a.archived && !matches!(a.kind, AccountKind::Card | AccountKind::Loan)
}

pub fn build(
    c: &(impl GoalReads + AccountBalances + SummaryReads + RegionReads + ?Sized),
    today: Date,
) -> AppResult<GoalList> {
    let (open, closed): (Vec<_>, Vec<_>) =
        c.goals()?.into_iter().partition(|g| g.closed_on.is_none());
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
    let expenses = summary::averages(c, today)?;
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
    let main = c.region()?.currency;
    totals.sort_by_key(|t| t.currency != main);
    let goals = open
        .into_iter()
        .zip(places)
        .map(|(g, places)| {
            let average = summary::total_average(&expenses, g.currency);
            view(c, g, places, average, today)
        })
        .collect::<AppResult<_>>()?;
    let mut closed = closed
        .into_iter()
        .map(|g| view(c, g, vec![], None, today))
        .collect::<AppResult<Vec<_>>>()?;
    closed.sort_by_key(|g| std::cmp::Reverse(g.closing.as_ref().map(|x| x.date)));
    Ok(GoalList { goals, closed, accounts: holders, totals })
}

fn view(
    c: &(impl GoalReads + ?Sized),
    g: Stored,
    places: Vec<GoalPlace>,
    monthly_expenses: Option<i64>,
    today: Date,
) -> AppResult<Goal> {
    let saved = sum(places.iter().map(|p| p.covered))?;
    let wanted = sum(places.iter().map(|p| p.wanted))?;
    let missing = (g.target - saved).max(0);
    let closing = match (g.closed_on, g.closed_amount) {
        (Some(date), Some(amount)) => {
            let purchase = g.transaction_id.map(|id| c.cost(&id).map(|cost| (id, cost)));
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

pub fn one(
    c: &(impl GoalReads + AccountBalances + SummaryReads + RegionReads + ?Sized),
    id: &str,
    today: Date,
) -> AppResult<Goal> {
    let GoalList { goals, closed, .. } = build(c, today)?;
    let mut all = goals.into_iter().chain(closed);
    all.find(|g| g.id == id).ok_or(AppError::NotFound(ErrorCode::GoalNotFound))
}

/// Whether an account has enough for a share, next to what the other goals ask for.
fn fits(all: &[Stored], id: &str, account: &Account, share: Share) -> AppResult<bool> {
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
