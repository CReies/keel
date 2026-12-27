//! Certificates of deposit: open, receive their interest, end and renew.

use super::{Move, Place, check_name, check_past, holder, take_back, transfer};
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::prices::stored_date;
use crate::web::JsonBody;
use axum::{
    Json,
    extract::{Path, Query},
};
use jiff::civil::Date;
use keel_application::input::check_id;
use keel_domain::investments::cdt::{CdtTerms, Interest, InterestPayment};
use keel_domain::money::{Currency, MAX_AMOUNT, sum};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum CdtStatus {
    Active,
    /// It ended and waits for an answer: received or renewed.
    Matured,
    Closed,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct ReceivedInterest {
    #[ts(type = "string")]
    pub date: Date,
    #[ts(type = "string")]
    pub received_on: Date,
    pub amount: i64,
    #[serde(skip)]
    #[ts(skip)]
    transaction_id: Option<String>,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct CdtClosing {
    #[ts(type = "string")]
    pub date: Date,
    /// Capital and net interest.
    pub amount: i64,
    /// The one it was renewed into.
    pub renewed_into: Option<String>,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct CdtView {
    pub id: String,
    pub account_id: String,
    pub name: String,
    pub terms: CdtTerms,
    pub version: i64,
    pub status: CdtStatus,
    /// Today, after the withholding: the capital and the interest not received yet.
    pub value: i64,
    /// Up to today. Once closed, what was really received.
    pub earned: Interest,
    /// Everything it will pay, if nothing changes.
    pub total: Interest,
    /// What arrives on the maturity: the capital and the last interest.
    pub at_maturity: i64,
    /// Interest whose day arrived and is not recorded.
    pub pending: Vec<InterestPayment>,
    /// Before the maturity.
    pub next: Option<InterestPayment>,
    pub received: Vec<ReceivedInterest>,
    pub closing: Option<CdtClosing>,
    pub renewed_from: Option<String>,
    /// What it took from the cash of its account and what it gave back.
    #[serde(skip)]
    #[ts(skip)]
    pub(super) cash: i64,
    #[serde(skip)]
    #[ts(skip)]
    transaction_id: Option<String>,
    #[serde(skip)]
    #[ts(skip)]
    closed_transaction_id: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct NewCdt {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub place: Place,
    pub name: String,
    pub terms: CdtTerms,
    /// The account the capital leaves from. Empty if it is already in the investment account.
    pub funding: Option<Funding>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct Funding {
    pub transaction_id: String,
    pub account_id: String,
    pub charges_gmf: bool,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct CdtEdit {
    pub version: i64,
    pub name: String,
    pub terms: CdtTerms,
}

/// Money a CDT pays.
#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct CdtReceipt {
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    pub transaction_id: String,
    /// Empty if it stays in the investment account.
    pub to_account_id: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct CdtRenewal {
    pub id: String,
    /// When the previous one ended and what it gave, capital and net interest.
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    pub name: String,
    pub terms: CdtTerms,
}

pub fn views(c: &Connection, account: Option<&str>, today: Date) -> ApiResult<Vec<CdtView>> {
    load(c, account, None, today)
}

fn find(c: &Connection, id: &str, today: Date) -> ApiResult<CdtView> {
    load(c, None, Some(id), today)?.pop().ok_or(ApiError::NotFound(ErrorCode::CdtNotFound))
}

struct Stored {
    id: String,
    account_id: String,
    name: String,
    terms: String,
    version: i64,
    transaction_id: Option<String>,
    renewed_from: Option<String>,
    closed_on: Option<String>,
    closed_amount: Option<i64>,
    closed_transaction_id: Option<String>,
    renewed_into: Option<String>,
}

fn load(
    c: &Connection,
    account: Option<&str>,
    id: Option<&str>,
    today: Date,
) -> ApiResult<Vec<CdtView>> {
    let rows: Vec<Stored> = c
        .prepare_cached(
            "SELECT d.id, d.account_id, d.name, d.terms, d.version, d.transaction_id, d.renewed_from,
                    d.closed_on, d.closed_amount, d.closed_transaction_id,
                    (SELECT id FROM cdts WHERE renewed_from = d.id)
             FROM cdts d WHERE (?1 IS NULL OR d.account_id = ?1) AND (?2 IS NULL OR d.id = ?2)
             ORDER BY d.closed_on IS NOT NULL, json_extract(d.terms, '$.maturity'), d.id",
        )?
        .query_map(params![account, id], |f| {
            Ok(Stored {
                id: f.get(0)?,
                account_id: f.get(1)?,
                name: f.get(2)?,
                terms: f.get(3)?,
                version: f.get(4)?,
                transaction_id: f.get(5)?,
                renewed_from: f.get(6)?,
                closed_on: f.get(7)?,
                closed_amount: f.get(8)?,
                closed_transaction_id: f.get(9)?,
                renewed_into: f.get(10)?,
            })
        })?
        .collect::<Result<_, _>>()?;
    rows.into_iter().map(|s| view(c, s, today)).collect()
}

fn received(c: &Connection, id: &str) -> ApiResult<Vec<ReceivedInterest>> {
    let rows: Vec<(String, String, i64, Option<String>)> = c
        .prepare_cached(
            "SELECT date, received_on, amount, transaction_id FROM cdt_payments
             WHERE cdt_id = ?1 ORDER BY date DESC",
        )?
        .query_map([id], |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?)))?
        .collect::<Result<_, _>>()?;
    rows.into_iter()
        .map(|(date, on, amount, transaction_id)| {
            Ok(ReceivedInterest {
                date: stored_date(&date)?,
                received_on: stored_date(&on)?,
                amount,
                transaction_id,
            })
        })
        .collect()
}

fn view(c: &Connection, s: Stored, today: Date) -> ApiResult<CdtView> {
    let terms: CdtTerms =
        serde_json::from_str(&s.terms).map_err(|e| ApiError::Internal(e.to_string()))?;
    // On a past day, only what had happened.
    let mut received = received(c, &s.id)?;
    received.retain(|r| r.received_on <= today);
    let paid: Vec<Date> = received.iter().map(|r| r.date).collect();
    let got = sum(received.iter().map(|r| r.amount))?;
    let closing = match (s.closed_on, s.closed_amount) {
        (Some(date), Some(amount)) => {
            Some(CdtClosing { date: stored_date(&date)?, amount, renewed_into: s.renewed_into })
        }
        _ => None,
    }
    .filter(|end| end.date <= today);
    let payments = terms.payments();
    let at_maturity = sum([terms.principal, payments.last().map_or(0, |p| p.interest.net)])?;
    let open = |p: &&InterestPayment| {
        closing.is_none() && p.date < terms.maturity && !paid.contains(&p.date)
    };
    let pending: Vec<_> =
        payments.iter().filter(open).filter(|p| p.date <= today).copied().collect();
    let next = payments.iter().filter(open).find(|p| p.date > today).copied();
    let (value, earned, back) = match &closing {
        Some(end) => {
            let net = sum([got, end.amount, -terms.principal])?;
            // What was withheld is not known: only what arrived.
            (0, Interest { gross: net, withheld: 0, net }, end.amount)
        }
        None => {
            let owed = terms.owed(today, &paid);
            let all = terms.owed(today, &[]);
            let earned = Interest { net: sum([got, owed.net])?, ..all };
            (sum([terms.principal, owed.net])?, earned, 0)
        }
    };
    Ok(CdtView {
        status: match &closing {
            Some(_) => CdtStatus::Closed,
            None if terms.maturity <= today => CdtStatus::Matured,
            None => CdtStatus::Active,
        },
        value,
        earned,
        total: terms.total(),
        at_maturity,
        pending,
        next,
        cash: sum([got, back, -terms.principal])?,
        received,
        closing,
        id: s.id,
        account_id: s.account_id,
        name: s.name,
        terms,
        version: s.version,
        renewed_from: s.renewed_from,
        transaction_id: s.transaction_id,
        closed_transaction_id: s.closed_transaction_id,
    })
}

fn check_terms(terms: &CdtTerms, today: Date) -> ApiResult<String> {
    if !terms.is_valid() {
        return Err(ApiError::Invalid(ErrorCode::InvalidCdtTerms));
    }
    check_past(terms.opened, today)?;
    serde_json::to_string(terms).map_err(|e| ApiError::Internal(e.to_string()))
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewCdt>) -> ApiResult<Json<CdtView>> {
    let (id, name) = (check_id(&d.id)?, check_name(&d.name)?);
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let terms = check_terms(&d.terms, today)?;
    let needs_rate = d.place.currency.is_some_and(|currency| currency != Currency::Cop);
    let result =
        e.db.write(move |c| {
            if c.prepare_cached("SELECT 1 FROM cdts WHERE id = ?1")?.exists([&id])? {
                return Ok(Json(find(c, &id, today)?));
            }
            let account = d.place.open(c, d.terms.opened, today, now)?;
            let transaction = match &d.funding {
                Some(f) => Some(fund(c, f, &name, &d.terms, &account.id, now)?),
                None => None,
            };
            c.execute(
                "INSERT INTO cdts (id, account_id, name, terms, transaction_id, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
                params![id, account.id, name, terms, transaction, now],
            )?;
            Ok(Json(find(c, &id, today)?))
        })
        .await?;
    if needs_rate {
        e.price_wanted.notify_one();
    }
    Ok(result)
}

fn fund(
    c: &Connection,
    f: &Funding,
    name: &str,
    terms: &CdtTerms,
    account: &str,
    now: i64,
) -> ApiResult<String> {
    let money = Move {
        id: &f.transaction_id,
        date: terms.opened,
        from: &f.account_id,
        to: account,
        amount: terms.principal,
        charges_gmf: f.charges_gmf,
        description: format!("Apertura de CDT: {name}"),
    };
    transfer(c, money, &f.account_id, now)
}

fn current(c: &Connection, id: &str, version: i64, today: Date) -> ApiResult<CdtView> {
    let cdt = find(c, id, today)?;
    if cdt.version != version {
        return Err(ApiError::Conflict(ErrorCode::InvestmentChanged));
    }
    Ok(cdt)
}

fn require_open(cdt: &CdtView) -> ApiResult<()> {
    if cdt.closing.is_some() {
        return Err(ApiError::Conflict(ErrorCode::CdtClosed));
    }
    Ok(())
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CdtEdit>,
) -> ApiResult<Json<CdtView>> {
    let name = check_name(&d.name)?;
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let terms = check_terms(&d.terms, today)?;
    e.db.write(move |c| {
        let cdt = current(c, &id, d.version, today)?;
        if cdt.terms != d.terms {
            require_open(&cdt)?;
            let dates: Vec<Date> = d.terms.payments().iter().map(|p| p.date).collect();
            let kept = |r: &ReceivedInterest| r.date < d.terms.maturity && dates.contains(&r.date);
            if !cdt.received.iter().all(kept) {
                return Err(ApiError::Conflict(ErrorCode::CdtHasPayments));
            }
        }
        // The transfer that funded it follows its amount and its day.
        let moved = (cdt.terms.principal, cdt.terms.opened) != (d.terms.principal, d.terms.opened);
        let source: Option<(String, bool)> = c
            .query_row(
                "SELECT p.account_id, EXISTS (SELECT 1 FROM entries g WHERE g.transaction_id = m.id AND g.role = 'gmf')
                 FROM transactions m JOIN entries p ON p.transaction_id = m.id AND p.role = 'main' AND p.amount < 0
                 WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = 'transfer'",
                [&cdt.transaction_id],
                |f| Ok((f.get(0)?, f.get(1)?)),
            )
            .optional()?;
        if let (true, Some((account_id, charges_gmf))) = (moved, source) {
            take_back(c, cdt.transaction_id.as_deref(), now)?;
            let transaction_id = uuid::Uuid::now_v7().to_string();
            let f = Funding { transaction_id, account_id, charges_gmf };
            let new = fund(c, &f, &name, &d.terms, &cdt.account_id, now)?;
            c.execute("UPDATE cdts SET transaction_id = ?2 WHERE id = ?1", [&id, &new])?;
        }
        c.execute(
            "UPDATE cdts SET name = ?2, terms = ?3, version = version + 1 WHERE id = ?1",
            params![id, name, terms],
        )?;
        Ok(Json(find(c, &id, today)?))
    })
    .await
}

#[derive(Deserialize)]
pub struct Version {
    pub version: i64,
}

/// As if it had never been recorded: takes back its transfers and, if it was a renewal, reopens the previous one.
pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let cdt = current(c, &id, v.version, today)?;
        require_not_renewed(&cdt)?;
        let payments = cdt.received.iter().map(|r| &r.transaction_id);
        for t in payments.chain([&cdt.transaction_id, &cdt.closed_transaction_id]) {
            take_back(c, t.as_deref(), now)?;
        }
        if let Some(previous) = &cdt.renewed_from {
            reopen_row(c, previous)?;
        }
        c.execute("DELETE FROM cdts WHERE id = ?1", [&id])?;
        Ok(Json(()))
    })
    .await
}

fn require_not_renewed(cdt: &CdtView) -> ApiResult<()> {
    if cdt.closing.as_ref().is_some_and(|end| end.renewed_into.is_some()) {
        return Err(ApiError::Conflict(ErrorCode::CdtRenewed));
    }
    Ok(())
}

fn reopen_row(c: &Connection, id: &str) -> ApiResult<()> {
    c.execute(
        "UPDATE cdts SET closed_on = NULL, closed_amount = NULL, closed_transaction_id = NULL,
                version = version + 1 WHERE id = ?1",
        [id],
    )?;
    Ok(())
}

fn check_receipt(cdt: &CdtView, date: Date, amount: i64, today: Date) -> ApiResult<()> {
    check_past(date, today)?;
    if amount <= 0 {
        return Err(ApiError::Invalid(ErrorCode::AmountNotPositive));
    }
    if amount > MAX_AMOUNT {
        return Err(ApiError::Invalid(ErrorCode::AmountTooLarge));
    }
    if date < cdt.terms.opened {
        return Err(ApiError::Invalid(ErrorCode::InvalidDate));
    }
    Ok(())
}

/// The transfer to the account where it arrived, if it left the investment account.
fn deliver(
    c: &Connection,
    cdt: &CdtView,
    r: &CdtReceipt,
    what: &str,
    now: i64,
) -> ApiResult<Option<String>> {
    let Some(to) = r.to_account_id.as_deref().filter(|to| *to != cdt.account_id) else {
        return Ok(None);
    };
    let money = Move {
        id: &r.transaction_id,
        date: r.date,
        from: &cdt.account_id,
        to,
        amount: r.amount,
        charges_gmf: false,
        description: format!("{what}: {}", cdt.name),
    };
    transfer(c, money, to, now).map(Some)
}

/// Interest received on one of its dates. Repeating it changes nothing.
pub async fn receive(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
    JsonBody(d): JsonBody<CdtReceipt>,
) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let cdt = find(c, &id, today)?;
        if cdt.received.iter().any(|r| r.date == date && r.amount == d.amount) {
            return Ok(Json(cdt));
        }
        require_open(&cdt)?;
        if !cdt.pending.iter().any(|p| p.date == date) {
            return Err(ApiError::Conflict(ErrorCode::CdtPaymentNotPending));
        }
        check_receipt(&cdt, d.date, d.amount, today)?;
        let transaction = deliver(c, &cdt, &d, "Intereses de CDT", now)?;
        c.execute(
            "INSERT INTO cdt_payments VALUES (?1, ?2, ?3, ?4, ?5)",
            params![id, date.to_string(), d.date.to_string(), d.amount, transaction],
        )?;
        touch(c, &id)?;
        Ok(Json(find(c, &id, today)?))
    })
    .await
}

fn touch(c: &Connection, id: &str) -> ApiResult<()> {
    c.execute("UPDATE cdts SET version = version + 1 WHERE id = ?1", [id])?;
    Ok(())
}

pub async fn forget_payment(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let cdt = find(c, &id, today)?;
        require_open(&cdt)?;
        if let Some(r) = cdt.received.iter().find(|r| r.date == date) {
            take_back(c, r.transaction_id.as_deref(), now)?;
            c.execute(
                "DELETE FROM cdt_payments WHERE cdt_id = ?1 AND date = ?2",
                [&id, &date.to_string()],
            )?;
            touch(c, &id)?;
        }
        Ok(Json(find(c, &id, today)?))
    })
    .await
}

fn check_closing(cdt: &CdtView, date: Date, amount: i64, today: Date) -> ApiResult<()> {
    require_open(cdt)?;
    if cdt.pending.iter().any(|p| p.date <= date) {
        return Err(ApiError::Conflict(ErrorCode::CdtPaymentsPending));
    }
    check_receipt(cdt, date, amount, today)
}

/// It ended, on its maturity or before: what arrived, with the capital.
pub async fn close(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CdtReceipt>,
) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let cdt = find(c, &id, today)?;
        let same = |end: &CdtClosing| {
            end.date == d.date && end.amount == d.amount && end.renewed_into.is_none()
        };
        if cdt.closing.as_ref().is_some_and(same) {
            return Ok(Json(cdt));
        }
        check_closing(&cdt, d.date, d.amount, today)?;
        let transaction = deliver(c, &cdt, &d, "Vencimiento de CDT", now)?;
        end(c, &id, d.date, d.amount, transaction)?;
        Ok(Json(find(c, &id, today)?))
    })
    .await
}

fn end(
    c: &Connection,
    id: &str,
    date: Date,
    amount: i64,
    transaction: Option<String>,
) -> ApiResult<()> {
    c.execute(
        "UPDATE cdts SET closed_on = ?2, closed_amount = ?3, closed_transaction_id = ?4,
                version = version + 1 WHERE id = ?1",
        params![id, date.to_string(), amount, transaction],
    )?;
    Ok(())
}

pub async fn reopen(e: AppState, Path(id): Path<String>) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let cdt = find(c, &id, today)?;
        require_not_renewed(&cdt)?;
        if cdt.closing.is_some() {
            take_back(c, cdt.closed_transaction_id.as_deref(), now)?;
            reopen_row(c, &id)?;
        }
        Ok(Json(find(c, &id, today)?))
    })
    .await
}

/// Ends one and opens the next with that money. What is left over stays in the account.
pub async fn renew(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CdtRenewal>,
) -> ApiResult<Json<CdtView>> {
    let (new, name) = (check_id(&d.id)?, check_name(&d.name)?);
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let terms = check_terms(&d.terms, today)?;
    e.db.write(move |c| {
        if c.prepare_cached("SELECT 1 FROM cdts WHERE id = ?1")?.exists([&new])? {
            return Ok(Json(find(c, &new, today)?));
        }
        let cdt = find(c, &id, today)?;
        holder(c, &cdt.account_id, today)?;
        check_closing(&cdt, d.date, d.amount, today)?;
        if d.terms.opened < d.date {
            return Err(ApiError::Invalid(ErrorCode::InvalidCdtTerms));
        }
        end(c, &id, d.date, d.amount, None)?;
        c.execute(
            "INSERT INTO cdts (id, account_id, name, terms, renewed_from, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
            params![new, cdt.account_id, name, terms, id, now],
        )?;
        Ok(Json(find(c, &new, today)?))
    })
    .await
}
