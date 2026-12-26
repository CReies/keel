//! Credit cards: their terms, their rates and what each cutoff charges.

pub mod ledger;
pub mod statements;

use crate::accounts::{self, AccountKind};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::web::JsonBody;
use crate::{AppState, transactions};
use axum::{
    Json,
    extract::{Path, Query},
};
use jiff::civil::Date;
use keel_domain::cards::{
    Bill, CardNature, CardRates, CardTerms, Event, MissingRate, Simulation, next_bill, project,
    simulate,
};
use keel_domain::money::rate::{DatedRate, Rate};
use keel_domain::money::{Currency, MAX_AMOUNT};
use keel_domain::transactions::TransactionKind;
use ledger::{Closed, Ledger};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// What a transaction means for its card.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export)]
pub struct CardDetail {
    pub nature: CardNature,
    pub installments: u32,
    pub with_interest: bool,
    /// Effective annual. Without it, that of the card on the day of the purchase.
    pub annual_rate: Option<Rate>,
    /// The purchase a payment or refund goes to.
    pub target_id: Option<String>,
}

#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export)]
pub struct CardInput {
    /// Zero the first time.
    pub version: i64,
    pub credit_limit: i64,
    pub last4: String,
    pub terms: CardTerms,
    pub rates: CardRates,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct CardSettings {
    pub version: i64,
    pub credit_limit: i64,
    pub last4: String,
    pub terms: CardTerms,
    pub rates: CardRates,
}

/// A card in the list. The figures are empty until its terms are known.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct CardSummary {
    pub account_id: String,
    pub name: String,
    pub currency: Currency,
    /// What is owed today, from its transactions. Negative if the balance is in favor.
    pub debt: i64,
    pub status: Option<CardStatus>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct CardStatus {
    pub last4: String,
    pub credit_limit: i64,
    /// Never below zero.
    pub available: i64,
    /// What is left to pay of the last minimum, and until when.
    pub minimum_pending: i64,
    #[ts(type = "string | null")]
    pub due: Option<Date>,
    pub overdue: bool,
    #[ts(type = "string")]
    pub next_cutoff: Date,
    pub missing_rates: Vec<MissingRate>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct CardView {
    pub summary: CardSummary,
    pub settings: Option<CardSettings>,
    pub detail: Option<CardProgress>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct CardProgress {
    /// From the most recent to the oldest.
    pub closed: Vec<CardCutoff>,
    /// The cutoff in progress, if the minimum is paid on time.
    pub next: Bill,
    /// The ones after it, with nothing else bought.
    pub later: Vec<LaterCutoff>,
    pub purchases: Vec<PendingPurchase>,
}

/// A cutoff: what Keel calculates and, if known, what the bank charged.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct CardCutoff {
    pub bill: Bill,
    pub real: Option<RealStatement>,
    /// Interest and fees charged that no transaction records yet.
    pub unrecorded: i64,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct RealStatement {
    #[ts(type = "string")]
    pub due: Date,
    pub minimum: i64,
    pub total: i64,
    pub alternative: Option<i64>,
    pub interest: i64,
    pub late_interest: i64,
    pub imported: bool,
    /// The statement before this one is missing, so the calculation starts from less.
    pub follows_gap: bool,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct LaterCutoff {
    #[ts(type = "string")]
    pub cutoff: Date,
    pub minimum: i64,
    pub interest: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct PendingPurchase {
    /// Or the line of the statement, if no transaction records it.
    pub transaction_id: String,
    pub description: String,
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    pub installments: u32,
    /// Those no cutoff has charged yet.
    pub installments_left: u32,
    pub installment: i64,
    /// What it adds to the next cutoff in interest.
    pub interest: i64,
    /// Already charged and not paid yet.
    pub billed: i64,
    /// When the last installment has to be paid.
    #[ts(type = "string | null")]
    pub ends: Option<Date>,
    /// Everything left to pay, billed or not.
    pub pending: i64,
    pub with_interest: bool,
    pub annual_rate: Option<Rate>,
}

fn invalid(code: ErrorCode) -> ApiError {
    ApiError::Invalid(code)
}

/// The account, if it is a card.
fn card_account(c: &Connection, id: &str, today: Date) -> ApiResult<accounts::Account> {
    let account = accounts::find(c, id, today)?;
    if account.kind != AccountKind::Card {
        return Err(invalid(ErrorCode::NotACard));
    }
    Ok(account)
}

pub fn settings(c: &Connection, account_id: &str) -> ApiResult<Option<CardSettings>> {
    let row: Option<(i64, i64, String, String)> = c
        .prepare_cached(
            "SELECT version, credit_limit, last4, terms FROM cards WHERE account_id = ?1",
        )?
        .query_row([account_id], |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?)))
        .optional()?;
    let Some((version, credit_limit, last4, terms)) = row else { return Ok(None) };
    let terms = serde_json::from_str(&terms).map_err(|e| ApiError::Internal(e.to_string()))?;
    let mut rates = CardRates::default();
    let mut s = c.prepare_cached(
        "SELECT kind, from_date, annual FROM card_rates WHERE account_id = ?1 ORDER BY from_date",
    )?;
    let list: Vec<(String, String, String)> = s
        .query_map([account_id], |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?)))?
        .collect::<Result<_, _>>()?;
    for (kind, from, annual) in list {
        let rate = DatedRate { from: stored_date(&from)?, annual: stored_rate(&annual)? };
        match kind.as_str() {
            "advance" => rates.advance.push(rate),
            "late" => rates.late.push(rate),
            _ => rates.purchase.push(rate),
        }
    }
    Ok(Some(CardSettings { version, credit_limit, last4, terms, rates }))
}

fn stored_date(text: &str) -> ApiResult<Date> {
    text.parse().map_err(|_| ApiError::Internal(format!("stored date: {text}")))
}

fn stored_rate(text: &str) -> ApiResult<Rate> {
    Rate::parse(text).ok_or_else(|| ApiError::Internal(format!("stored rate: {text}")))
}

/// Saves the terms of a card. Must run inside a transaction.
fn save(c: &Connection, id: &str, d: &CardInput, import_id: Option<&str>) -> ApiResult<()> {
    let last4 = d.last4.trim();
    let digits = last4.bytes().all(|b| b.is_ascii_digit());
    if !(last4.is_empty() || last4.len() == 4 && digits) {
        return Err(invalid(ErrorCode::OnlyLastFourDigits));
    }
    if !d.terms.is_valid() || !(0..=MAX_AMOUNT).contains(&d.credit_limit) {
        return Err(invalid(ErrorCode::InvalidCardTerms));
    }
    let terms = serde_json::to_string(&d.terms).map_err(|e| ApiError::Internal(e.to_string()))?;
    c.execute(
        "INSERT INTO cards (account_id, credit_limit, last4, terms, import_id)
         VALUES (?1, ?2, ?3, ?4, ?5)
         ON CONFLICT DO UPDATE SET credit_limit = excluded.credit_limit, last4 = excluded.last4,
           terms = excluded.terms, import_id = excluded.import_id, version = version + 1",
        params![id, d.credit_limit, last4, terms, import_id],
    )?;
    c.execute("DELETE FROM card_rates WHERE account_id = ?1", [id])?;
    let mut s = c.prepare_cached(
        "INSERT INTO card_rates (account_id, kind, from_date, annual) VALUES (?1, ?2, ?3, ?4)
         ON CONFLICT DO UPDATE SET annual = excluded.annual",
    )?;
    for (kind, list) in
        [("purchase", &d.rates.purchase), ("advance", &d.rates.advance), ("late", &d.rates.late)]
    {
        for r in list {
            transactions::check_date(r.from)?;
            s.execute(params![id, kind, r.from.to_string(), r.annual.to_string()])?;
        }
    }
    Ok(())
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CardInput>,
) -> ApiResult<Json<CardView>> {
    let today = e.clock.today();
    e.db.write(move |c| {
        card_account(c, &id, today)?;
        if settings(c, &id)?.map_or(0, |s| s.version) != d.version {
            return Err(ApiError::Conflict(ErrorCode::AccountChanged));
        }
        save(c, &id, &d, None)?;
        Ok(Json(view(c, &id, today)?))
    })
    .await
}

pub async fn list(e: AppState) -> ApiResult<Json<Vec<CardSummary>>> {
    let today = e.clock.today();
    e.db.read(move |c| Ok(Json(all(c, today)?))).await
}

/// Those in use, with what is owed today.
pub fn all(c: &Connection, today: Date) -> ApiResult<Vec<CardSummary>> {
    let list = accounts::all(c, today)?;
    let cards = list.into_iter().filter(|a| a.kind == AccountKind::Card && !a.archived);
    cards
        .map(|a| {
            let Some(s) = settings(c, &a.id)? else { return Ok(summary(&a, None)) };
            let run = Ledger::load(c, &a.id, &s)?.run(today);
            Ok(summary(&a, Some((&s, &run))))
        })
        .collect()
}

fn summary(a: &accounts::Account, card: Option<(&CardSettings, &ledger::Run)>) -> CardSummary {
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

pub async fn show(e: AppState, Path(id): Path<String>) -> ApiResult<Json<CardView>> {
    let today = e.clock.today();
    e.db.read(move |c| Ok(Json(view(c, &id, today)?))).await
}

/// More than any installment plan lasts.
const HORIZON: usize = 120;

fn view(c: &Connection, id: &str, today: Date) -> ApiResult<CardView> {
    let account = card_account(c, id, today)?;
    let Some(s) = settings(c, id)? else {
        return Ok(CardView { summary: summary(&account, None), settings: None, detail: None });
    };
    let book = Ledger::load(c, id, &s)?;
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
    let closed = run.closed.into_iter().rev().map(Closed::into_view).collect();
    let detail = Some(CardProgress { closed, next, later, purchases });
    Ok(CardView { summary, settings: Some(s), detail })
}

/// What is owed of each purchase in the cards whose terms are known.
pub fn purchases(
    c: &Connection,
    today: Date,
) -> ApiResult<Vec<(CardSummary, Vec<PendingPurchase>)>> {
    let mut list = vec![];
    for a in accounts::all(c, today)? {
        if a.kind == AccountKind::Card && !a.archived {
            let v = view(c, &a.id, today)?;
            list.extend(v.detail.map(|d| (v.summary, d.purchases)));
        }
    }
    Ok(list)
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

/// What every card asks for: what is left of the last minimum and the ones to come.
pub fn dues(c: &Connection, today: Date) -> ApiResult<Vec<CardDue>> {
    let mut dues = vec![];
    for a in accounts::all(c, today)? {
        if a.kind != AccountKind::Card || a.archived {
            continue;
        }
        let Some(s) = settings(c, &a.id)? else { continue };
        let run = Ledger::load(c, &a.id, &s)?.run(today);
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

pub async fn simulation(
    e: AppState,
    Path(id): Path<String>,
    Query(q): Query<SimulationQuery>,
) -> ApiResult<Json<Simulation>> {
    let today = e.clock.today();
    if q.amount <= 0 {
        return Err(invalid(ErrorCode::AmountNotPositive));
    }
    if q.amount > MAX_AMOUNT {
        return Err(invalid(ErrorCode::AmountTooLarge));
    }
    transactions::check_date(q.date)?;
    e.db.read(move |c| {
        card_account(c, &id, today)?;
        let s = settings(c, &id)?.ok_or(invalid(ErrorCode::CardNotConfigured))?;
        let run = Ledger::load(c, &id, &s)?.run(today);
        // A payment beyond the cutoff in progress would skip it.
        if q.date < today || q.date > run.state.next_cutoff(&s.terms, today) {
            return Err(invalid(ErrorCode::PaymentDateOutOfRange));
        }
        let payment = Event {
            target: q.target,
            ..Event::new("simulation", q.date, CardNature::Payment, q.amount)
        };
        Ok(Json(simulate(&run.state, &s.terms, &s.rates, &payment)))
    })
    .await
}

pub fn detail_of(c: &Connection, transaction_id: &str) -> ApiResult<Option<CardDetail>> {
    let row = c
        .prepare_cached(
            "SELECT nature, installments, with_interest, annual_rate, target_id
             FROM card_details WHERE transaction_id = ?1",
        )?
        .query_row([transaction_id], |f| read_detail(f, 0))
        .optional()?;
    Ok(row)
}

fn read_detail(f: &rusqlite::Row, i: usize) -> rusqlite::Result<CardDetail> {
    let wrong = || rusqlite::Error::InvalidQuery;
    let rate: Option<String> = f.get(i + 3)?;
    Ok(CardDetail {
        nature: CardNature::from_code(f.get_ref(i)?.as_str()?).ok_or_else(wrong)?,
        installments: f.get(i + 1)?,
        with_interest: f.get(i + 2)?,
        annual_rate: rate.map(|r| Rate::parse(&r).ok_or_else(wrong)).transpose()?,
        target_id: f.get(i + 4)?,
    })
}

/// Saves what a transaction typed by the user means for its card.
pub fn save_detail(c: &Connection, d: &transactions::TransactionInput) -> ApiResult<()> {
    let Some(detail) = &d.card else { return Ok(()) };
    let is_card = |id: &str| -> ApiResult<bool> {
        Ok(c.prepare_cached("SELECT 1 FROM accounts WHERE id = ?1 AND role = 'card'")?
            .exists([id])?)
    };
    let to_card = d.to_account_id.as_deref().map_or(Ok(false), is_card)?;
    if !is_card(&d.account_id)? && !to_card {
        return Err(invalid(ErrorCode::NotACard));
    }
    let fits = match (d.kind, detail.nature) {
        (TransactionKind::Transfer, CardNature::Payment) => to_card,
        (TransactionKind::Transfer, CardNature::Advance) => !to_card,
        (TransactionKind::Transfer, _) => false,
        (TransactionKind::Expense, CardNature::Refund) => d.amount < 0,
        (TransactionKind::Expense, n) => d.amount > 0 && !n.is_credit(),
        (_, n) => n.is_credit() == (d.amount > 0),
    };
    if !fits {
        return Err(invalid(ErrorCode::InvalidData));
    }
    if !(1..=120).contains(&detail.installments) {
        return Err(invalid(ErrorCode::InvalidInstallments));
    }
    if let Some(target) = &detail.target_id {
        let exists = c
            .prepare_cached("SELECT 1 FROM transactions WHERE id = ?1 AND id <> ?2")?
            .exists([target, &d.id])?;
        if !exists {
            return Err(invalid(ErrorCode::PurchaseNotFound));
        }
    }
    write_detail(c, &d.id, detail, None)
}

fn write_detail(
    c: &Connection,
    transaction_id: &str,
    d: &CardDetail,
    import_id: Option<&str>,
) -> ApiResult<()> {
    c.prepare_cached(
        "INSERT OR REPLACE INTO card_details
           (transaction_id, nature, installments, with_interest, annual_rate, target_id, import_id)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
    )?
    .execute(params![
        transaction_id,
        d.nature.code(),
        d.installments,
        d.with_interest,
        d.annual_rate.map(|r| r.to_string()),
        d.target_id,
        import_id
    ])?;
    Ok(())
}
