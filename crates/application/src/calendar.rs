//! What has to be paid and received between two dates: what is scheduled and the cards.
use crate::{Reading, accounts, error::AppResult, loans, schedules::OccurrenceStatus};
use jiff::civil::Date;
use keel_domain::loans::LoanDirection;
use keel_domain::money::Currency;
use keel_domain::transactions::TransactionKind;
use serde::Serialize;
use std::collections::HashSet;
use ts_rs::TS;
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "schedules/")]
pub enum CalendarSource {
    Schedule,
    Card,
    /// Interest or maturity of a CDT.
    Cdt,
    /// The day a loan has to be paid in full.
    Loan,
}

/// What it does to the money of the user.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "schedules/")]
pub enum CalendarFlow {
    Pay,
    Receive,
    /// Between their own accounts.
    Move,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "schedules/")]
pub enum CalendarStatus {
    Recorded,
    /// Its date arrived and it is not recorded.
    Due,
    Upcoming,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct CalendarItem {
    #[ts(type = "string")]
    pub date: Date,
    pub source: CalendarSource,
    /// Of the schedule or of the account of the card.
    pub id: String,
    pub name: String,
    pub kind: TransactionKind,
    pub flow: CalendarFlow,
    pub amount: i64,
    pub currency: Currency,
    pub status: CalendarStatus,
    /// Charged to a card: the money leaves when the card is paid.
    pub on_card: bool,
    /// The minimum of a cutoff that has not arrived.
    pub estimated: bool,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct CalendarTotal {
    pub currency: Currency,
    /// What is left to pay from the accounts, with what is overdue.
    pub to_pay: i64,
    pub to_receive: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct Calendar {
    /// Unresolved from before the first day. Only if the range includes today.
    pub overdue: Vec<CalendarItem>,
    pub items: Vec<CalendarItem>,
    pub totals: Vec<CalendarTotal>,
}

/// A payment to a card with its date.
pub struct CardDue {
    pub account_id: String,
    pub name: String,
    pub currency: Currency,
    pub date: Date,
    pub amount: i64,
    /// Of a cutoff that has not arrived: with what was bought up to today.
    pub estimated: bool,
}

pub fn build(c: &dyn Reading, from: Date, to: Date, today: Date) -> AppResult<Calendar> {
    let mut all = vec![];
    let scheduled = add_schedules(c, today, to, &mut all)?;
    add_cards(c, today, &mut all)?;
    add_cdts(c, today, &mut all)?;
    add_loans(c, today, scheduled, &mut all)?;
    all.sort_by(|a, b| (a.date, &a.name).cmp(&(b.date, &b.name)));
    let (mut overdue, mut items) = (vec![], vec![]);
    for i in all {
        if (from..=to).contains(&i.date) {
            items.push(i);
        } else if i.date < from && from <= today && today <= to && i.status == CalendarStatus::Due {
            overdue.push(i);
        }
    }
    let totals = totals(overdue.iter().chain(&items), c.region()?.currency);
    Ok(Calendar { overdue, items, totals })
}

fn add_schedules(
    c: &dyn Reading,
    today: Date,
    to: Date,
    all: &mut Vec<CalendarItem>,
) -> AppResult<HashSet<String>> {
    // The loans something scheduled pays: their last day would count the same money again.
    let mut scheduled = HashSet::new();
    for s in c.schedules(None)? {
        let target = s.to_account_id.as_deref();
        let paid = target.map(|id| c.loan_direction(id)).transpose()?.flatten();
        let collected = c.loan_direction(&s.account_id)?;
        let flow = match (s.kind, paid, collected) {
            (TransactionKind::Income, ..) => CalendarFlow::Receive,
            (TransactionKind::Expense, ..) => CalendarFlow::Pay,
            (_, Some(LoanDirection::Borrowed), _) => CalendarFlow::Pay,
            (_, _, Some(LoanDirection::Lent)) => CalendarFlow::Receive,
            _ => CalendarFlow::Move,
        };
        if s.kind == TransactionKind::Transfer && s.agenda().open().next().is_some() {
            scheduled.extend(target.map(str::to_owned));
            scheduled.insert(s.account_id.clone());
        }
        let item = |date: Date, amount: i64, status| CalendarItem {
            date,
            source: CalendarSource::Schedule,
            id: s.id.clone(),
            name: s.name.clone(),
            kind: s.kind,
            flow,
            amount,
            currency: s.currency,
            status,
            on_card: s.on_card,
            estimated: false,
        };
        all.extend(s.agenda().open().take_while(|d| *d <= to).map(|d| {
            let status = if d <= today { CalendarStatus::Due } else { CalendarStatus::Upcoming };
            item(d, s.price(d), status)
        }));
        for o in c.occurrence_history(&s.id)? {
            if let (OccurrenceStatus::Recorded | OccurrenceStatus::Linked, Some(amount)) =
                (o.status, o.amount)
            {
                all.push(item(o.date, amount, CalendarStatus::Recorded));
            }
        }
    }
    Ok(scheduled)
}

fn add_cards(c: &dyn Reading, today: Date, all: &mut Vec<CalendarItem>) -> AppResult<()> {
    all.extend(crate::cards::dues(c, today)?.into_iter().map(|d| CalendarItem {
        date: d.date,
        source: CalendarSource::Card,
        id: d.account_id,
        name: d.name,
        kind: TransactionKind::Transfer,
        flow: CalendarFlow::Pay,
        amount: d.amount,
        currency: d.currency,
        status: if d.date <= today { CalendarStatus::Due } else { CalendarStatus::Upcoming },
        on_card: false,
        estimated: d.estimated,
    }));
    Ok(())
}

fn add_cdts(c: &dyn Reading, today: Date, all: &mut Vec<CalendarItem>) -> AppResult<()> {
    for d in
        crate::investments::cdts::views(c, None, today)?.into_iter().filter(|d| d.closing.is_none())
    {
        let currency = accounts::for_rules(c, &d.account_id).map(|a| a.currency)?;
        let item = |date: Date, amount: i64| CalendarItem {
            date,
            source: CalendarSource::Cdt,
            id: d.id.clone(),
            name: d.name.clone(),
            kind: TransactionKind::Income,
            flow: CalendarFlow::Receive,
            amount,
            currency,
            status: if date <= today { CalendarStatus::Due } else { CalendarStatus::Upcoming },
            on_card: false,
            estimated: false,
        };
        let received = |date: Date| d.received.iter().any(|r| r.date == date);
        let interest = d.terms.payments();
        let interest = interest.iter().filter(|p| p.date < d.terms.maturity && !received(p.date));
        all.extend(interest.map(|p| item(p.date, p.interest.net)));
        all.push(item(d.terms.maturity, d.at_maturity));
    }
    Ok(())
}

fn add_loans(
    c: &dyn Reading,
    today: Date,
    scheduled: HashSet<String>,
    all: &mut Vec<CalendarItem>,
) -> AppResult<()> {
    for l in loans::dues(c, today)?.into_iter().filter(|l| !scheduled.contains(&l.id)) {
        let Some(date) = l.due else { continue };
        all.push(CalendarItem {
            date,
            source: CalendarSource::Loan,
            id: l.id,
            name: l.name,
            kind: TransactionKind::Transfer,
            flow: match l.direction {
                LoanDirection::Borrowed => CalendarFlow::Pay,
                LoanDirection::Lent => CalendarFlow::Receive,
            },
            amount: l.owed,
            currency: l.currency,
            status: if date <= today { CalendarStatus::Due } else { CalendarStatus::Upcoming },
            on_card: false,
            estimated: false,
        });
    }
    Ok(())
}

fn totals<'a>(items: impl Iterator<Item = &'a CalendarItem>, main: Currency) -> Vec<CalendarTotal> {
    let mut all: Vec<CalendarTotal> = vec![];
    for i in items.filter(|i| i.status != CalendarStatus::Recorded && !i.on_card) {
        let (pay, receive) = match i.flow {
            CalendarFlow::Pay => (i.amount, 0),
            CalendarFlow::Receive => (0, i.amount),
            CalendarFlow::Move => continue,
        };
        let t = match all.iter().position(|t| t.currency == i.currency) {
            Some(n) => &mut all[n],
            None => {
                all.push(CalendarTotal { currency: i.currency, to_pay: 0, to_receive: 0 });
                let last = all.len() - 1;
                &mut all[last]
            }
        };
        t.to_pay = t.to_pay.saturating_add(pay);
        t.to_receive = t.to_receive.saturating_add(receive);
    }
    all.sort_by_key(|t| t.currency != main);
    all
}
