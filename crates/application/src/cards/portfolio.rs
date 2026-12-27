//! Credit cards: their terms, their rates and what each cutoff charges.
use super::model::*;
use crate::accounts::{self, AccountKind};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use crate::{Reading, Writing};
use jiff::civil::Date;
use keel_domain::cards::book::{Closed, Ledger, Run};
use keel_domain::cards::{Bill, CardNature, Event, Simulation, next_bill, project, simulate};
use keel_domain::money::MAX_AMOUNT;
use serde::Deserialize;

pub(super) fn invalid(code: ErrorCode) -> AppError {
    AppError::Invalid(code)
}

/// The account, if it is a card.
pub(super) fn card_account(c: &dyn Reading, id: &str, today: Date) -> AppResult<accounts::Account> {
    let account = accounts::find(c, id, today)?;
    if account.kind != AccountKind::Card {
        return Err(invalid(ErrorCode::NotACard));
    }
    Ok(account)
}

impl From<Closed> for CardCutoff {
    fn from(c: Closed) -> Self {
        Self { bill: c.bill, real: c.real, unrecorded: c.unrecorded.iter().sum() }
    }
}

pub(super) fn ledger<'a>(
    c: &dyn Reading,
    id: &str,
    settings: &'a CardSettings,
) -> AppResult<Ledger<'a>> {
    let statements = c.card_statements(id)?;
    let movements = c.card_movements(id)?;
    Ok(Ledger::new(&settings.terms, &settings.rates, movements, statements))
}
/// Saves the terms of a card. Must run inside a transaction.
pub(super) fn save(
    c: &dyn Writing,
    id: &str,
    d: &CardInput,
    import_id: Option<&str>,
) -> AppResult<()> {
    let last4 = d.last4.trim();
    let digits = last4.bytes().all(|b| b.is_ascii_digit());
    if !(last4.is_empty() || last4.len() == 4 && digits) {
        return Err(invalid(ErrorCode::OnlyLastFourDigits));
    }
    if !d.terms.is_valid() || !(0..=MAX_AMOUNT).contains(&d.credit_limit) {
        return Err(invalid(ErrorCode::InvalidCardTerms));
    }
    for rate in d.rates.purchase.iter().chain(&d.rates.advance).chain(&d.rates.late) {
        check_date(rate.from)?;
    }
    c.replace_card_terms(id, d, import_id)
}

pub fn edit(c: &dyn Writing, id: &str, d: CardInput, today: Date) -> AppResult<CardView> {
    card_account(c, id, today)?;
    if c.card_settings(id)?.map_or(0, |s| s.version) != d.version {
        return Err(AppError::Conflict(ErrorCode::AccountChanged));
    }
    save(c, id, &d, None)?;
    view(c, id, today)
}
/// Those in use, with what is owed today.
pub fn all(c: &dyn Reading, today: Date) -> AppResult<Vec<CardSummary>> {
    let list = accounts::all(c, today)?;
    let cards = list.into_iter().filter(|a| a.kind == AccountKind::Card && !a.archived);
    cards
        .map(|a| {
            let Some(s) = c.card_settings(&a.id)? else { return Ok(summary(&a, None)) };
            let run = ledger(c, &a.id, &s)?.run(today);
            Ok(summary(&a, Some((&s, &run))))
        })
        .collect()
}

fn summary(a: &accounts::Account, card: Option<(&CardSettings, &Run)>) -> CardSummary {
    let debt = -a.balance;
    let status = card.map(|(s, run)| {
        let minimum_pending = run.state.minimum_pending();
        CardStatus {
            last4: s.last4.clone(),
            credit_limit: s.credit_limit,
            available: (s.credit_limit - debt).max(0),
            minimum_pending,
            due: run.closed.last().filter(|_| minimum_pending > 0).map(Closed::due),
            overdue: run.state.plans.iter().any(|p| p.overdue > 0),
            next_cutoff: run.state.next_cutoff(&s.terms, run.today),
            missing_rates: run.missing_rates(&s.terms, &s.rates),
        }
    });
    CardSummary {
        account_id: a.id.clone(),
        name: a.name.clone(),
        currency: a.currency,
        debt,
        status,
    }
}

/// More than any installment plan lasts.
const HORIZON: usize = 120;

pub fn view(c: &dyn Reading, id: &str, today: Date) -> AppResult<CardView> {
    let account = card_account(c, id, today)?;
    let Some(s) = c.card_settings(id)? else {
        return Ok(CardView { summary: summary(&account, None), settings: None, detail: None });
    };
    let book = ledger(c, id, &s)?;
    let run = book.run(today);
    let mut state = run.state.clone();
    let next = next_bill(&mut state, &s.terms, &s.rates, today, &run.future);
    let projected = project(state, &s.terms, &s.rates, HORIZON);
    // The last cutoff that charges a purchase, or the one that already did.
    let due = run.closed.last().map(Closed::due);
    let ends = |id: &str| {
        let charges = |b: &&Bill| b.plans.iter().any(|p| p.id == id && p.capital > 0);
        projected.iter().rev().chain([&next]).find(charges).map(|b| b.due).or(due)
    };
    let interest =
        |id: &str| next.plans.iter().filter(|p| p.id == id).map(|p| p.interest).sum::<i64>();
    let later = projected
        .iter()
        .map(|b| LaterCutoff {
            cutoff: b.cutoff,
            minimum: b.minimum,
            interest: b.breakdown.interest + b.breakdown.late_interest,
        })
        .collect();
    let mut purchases: Vec<PendingPurchase> = run
        .state
        .plans
        .iter()
        .filter(|p| p.pending() > 0)
        .filter_map(|p| {
            let description = book.descriptions.get(&p.id)?.clone();
            Some(PendingPurchase {
                transaction_id: p.id.clone(),
                description,
                date: p.date,
                amount: p.amount,
                installments: p.installments,
                installments_left: if p.unbilled == 0 { 0 } else { p.installments - p.billed },
                installment: p.quota.min(p.pending()),
                interest: interest(&p.id),
                billed: p.pending() - p.unbilled,
                ends: ends(&p.id),
                pending: p.pending(),
                with_interest: p.with_interest,
                annual_rate: p.rate.filter(|_| p.with_interest),
            })
        })
        .collect();
    purchases.sort_by_key(|p| std::cmp::Reverse((p.installments_left, p.date)));
    let summary = summary(&account, Some((&s, &run)));
    let closed = run.closed.into_iter().rev().map(CardCutoff::from).collect();
    let detail = Some(CardProgress { closed, next, later, purchases });
    Ok(CardView { summary, settings: Some(s), detail })
}

/// What is owed of each purchase in the cards whose terms are known.
pub fn purchases(
    c: &dyn Reading,
    today: Date,
) -> AppResult<Vec<(CardSummary, Vec<PendingPurchase>)>> {
    let mut list = vec![];
    for a in accounts::all(c, today)? {
        if a.kind == AccountKind::Card && !a.archived {
            let v = view(c, &a.id, today)?;
            list.extend(v.detail.map(|d| (v.summary, d.purchases)));
        }
    }
    Ok(list)
}

use crate::calendar::CardDue;

/// What every card asks for: what is left of the last minimum and the ones to come.
pub fn dues(c: &dyn Reading, today: Date) -> AppResult<Vec<CardDue>> {
    let mut dues = vec![];
    for a in accounts::all(c, today)? {
        if a.kind != AccountKind::Card || a.archived {
            continue;
        }
        let Some(s) = c.card_settings(&a.id)? else { continue };
        let run = ledger(c, &a.id, &s)?.run(today);
        let mut add = |date, amount, estimated| {
            if amount > 0 {
                let (account_id, name) = (a.id.clone(), a.name.clone());
                let currency = a.currency;
                dues.push(CardDue { account_id, name, currency, date, amount, estimated });
            }
        };
        if let Some(last) = run.closed.last() {
            add(last.due(), run.state.minimum_pending(), false);
        }
        let mut state = run.state;
        let next = next_bill(&mut state, &s.terms, &s.rates, today, &run.future);
        add(next.due, next.minimum, true);
        for b in project(state, &s.terms, &s.rates, HORIZON) {
            add(b.due, b.minimum, true);
        }
    }
    Ok(dues)
}

#[derive(Deserialize)]
pub struct SimulationQuery {
    amount: i64,
    date: Date,
    target: Option<String>,
}

pub fn simulation(
    c: &dyn Reading,
    id: &str,
    q: SimulationQuery,
    today: Date,
) -> AppResult<Simulation> {
    if q.amount <= 0 {
        return Err(invalid(ErrorCode::AmountNotPositive));
    }
    if q.amount > MAX_AMOUNT {
        return Err(invalid(ErrorCode::AmountTooLarge));
    }
    check_date(q.date)?;
    card_account(c, id, today)?;
    let s = c.card_settings(id)?.ok_or(invalid(ErrorCode::CardNotConfigured))?;
    let run = ledger(c, id, &s)?.run(today);
    // A payment beyond the cutoff in progress would skip it.
    if q.date < today || q.date > run.state.next_cutoff(&s.terms, today) {
        return Err(invalid(ErrorCode::PaymentDateOutOfRange));
    }
    let payment = Event {
        target: q.target,
        ..Event::new("simulation", q.date, CardNature::Payment, q.amount)
    };
    Ok(simulate(&run.state, &s.terms, &s.rates, &payment))
}
