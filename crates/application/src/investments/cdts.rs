//! Certificates of deposit: open, receive their interest, end and renew.
use super::{Move, Place, check_name, check_past, holder, take_back, transfer};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_id;
use crate::{Reading, Writing};
use jiff::civil::Date;
use keel_domain::investments::cdt::{CdtTerms, Interest, InterestPayment};
use keel_domain::money::{MAX_AMOUNT, sum};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "investments/")]
pub enum CdtStatus {
    Active,
    /// It ended and waits for an answer: received or renewed.
    Matured,
    Closed,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct ReceivedInterest {
    #[ts(type = "string")]
    pub date: Date,
    #[ts(type = "string")]
    pub received_on: Date,
    pub amount: i64,
    #[serde(skip)]
    #[ts(skip)]
    pub transaction_id: Option<String>,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct CdtClosing {
    #[ts(type = "string")]
    pub date: Date,
    /// Capital and net interest.
    pub amount: i64,
    /// The one it was renewed into.
    pub renewed_into: Option<String>,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "investments/")]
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
#[ts(export, export_to = "investments/")]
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
#[ts(export, export_to = "investments/")]
pub struct Funding {
    pub transaction_id: String,
    pub account_id: String,
    pub charges_gmf: bool,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct CdtEdit {
    pub version: i64,
    pub name: String,
    pub terms: CdtTerms,
}

/// Money a CDT pays.
#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct CdtReceipt {
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    pub transaction_id: String,
    /// Empty if it stays in the investment account.
    pub to_account_id: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct CdtRenewal {
    pub id: String,
    /// When the previous one ended and what it gave, capital and net interest.
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    pub name: String,
    pub terms: CdtTerms,
}

pub struct Stored {
    pub id: String,
    pub account_id: String,
    pub name: String,
    pub terms: String,
    pub version: i64,
    pub transaction_id: Option<String>,
    pub renewed_from: Option<String>,
    pub closed_on: Option<String>,
    pub closed_amount: Option<i64>,
    pub closed_transaction_id: Option<String>,
    pub renewed_into: Option<String>,
}

pub trait CdtReads {
    fn cdts(&self, account: Option<&str>, id: Option<&str>) -> AppResult<Vec<Stored>>;
    fn received(&self, id: &str) -> AppResult<Vec<ReceivedInterest>>;
    fn has_cdt(&self, id: &str) -> AppResult<bool>;
    fn cdt_source(&self, transaction: Option<&str>) -> AppResult<Option<(String, bool)>>;
}

pub trait CdtWrites {
    fn insert_cdt(
        &self,
        id: &str,
        account: &str,
        name: &str,
        terms: &str,
        transaction: Option<String>,
        now: i64,
    ) -> AppResult<()>;
    fn set_cdt_funding(&self, id: &str, new: &str) -> AppResult<()>;
    fn edit_cdt(&self, id: &str, name: &str, terms: &str) -> AppResult<()>;
    fn remove_cdt(&self, id: &str) -> AppResult<()>;
    fn reopen_cdt(&self, id: &str) -> AppResult<()>;
    fn receive_interest(
        &self,
        id: &str,
        date: Date,
        d: &CdtReceipt,
        transaction: Option<String>,
    ) -> AppResult<()>;
    fn remove_interest(&self, id: &str, date: Date) -> AppResult<()>;
    fn end_cdt(
        &self,
        id: &str,
        date: Date,
        amount: i64,
        transaction: Option<String>,
    ) -> AppResult<()>;
    fn renew_cdt(
        &self,
        new: &str,
        account: &str,
        name: &str,
        terms: &str,
        id: &str,
        now: i64,
    ) -> AppResult<()>;
}

pub fn views(c: &dyn Reading, account: Option<&str>, today: Date) -> AppResult<Vec<CdtView>> {
    load(c, account, None, today)
}

fn find(c: &dyn Reading, id: &str, today: Date) -> AppResult<CdtView> {
    load(c, None, Some(id), today)?.pop().ok_or(AppError::NotFound(ErrorCode::CdtNotFound))
}

fn load(
    c: &dyn Reading,
    account: Option<&str>,
    id: Option<&str>,
    today: Date,
) -> AppResult<Vec<CdtView>> {
    let rows = c.cdts(account, id)?;
    rows.into_iter().map(|s| view(c, s, today)).collect()
}

fn view(c: &dyn Reading, s: Stored, today: Date) -> AppResult<CdtView> {
    let terms: CdtTerms =
        serde_json::from_str(&s.terms).map_err(|e| AppError::Internal(e.to_string()))?;
    // On a past day, only what had happened.
    let mut received = c.received(&s.id)?;
    received.retain(|r| r.received_on <= today);
    let paid: Vec<Date> = received.iter().map(|r| r.date).collect();
    let got = sum(received.iter().map(|r| r.amount))?;
    let closing = match (s.closed_on, s.closed_amount) {
        (Some(date), Some(amount)) => Some(CdtClosing {
            date: date.parse().map_err(|_| AppError::Internal(format!("stored date: {date}")))?,
            amount,
            renewed_into: s.renewed_into,
        }),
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

mod changes;
pub use changes::*;
