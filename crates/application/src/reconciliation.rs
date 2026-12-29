use crate::accounts::{self, Account, AccountBalances};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::region::RegionReads;
use crate::transactions::{self, Transaction, TransactionReads};
use jiff::{ToSpan, civil::Date};
use keel_domain::reconciliation::{Explanation, Record, explain};
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;
use ts_rs::TS;

#[derive(Deserialize)]
pub struct ReconciliationQuery {
    date: Date,
    /// What the bank says, in cents. Without it only the status is returned.
    balance: Option<i64>,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "accounts/")]
pub struct Reconciliation {
    pub keel_balance: i64,
    /// Bank minus Keel.
    pub difference: Option<i64>,
    pub explanations: Vec<Explanation>,
    /// The transactions the explanations mention.
    pub transactions: Vec<Transaction>,
    /// Most recent closings first.
    pub closings: Vec<Closing>,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "accounts/")]
pub struct Closing {
    pub date: String,
    pub balance: i64,
    /// How much the balance of that date has moved since then.
    pub change: i64,
    /// What was touched after closing. Only if the balance changed.
    pub changed: Vec<Changed>,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "accounts/")]
pub struct Changed {
    pub id: String,
    pub date: String,
    pub description: String,
    pub deleted: bool,
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "accounts/")]
pub struct NewClosing {
    #[ts(type = "string")]
    pub date: Date,
    pub balance: i64,
}

pub trait ReconciliationReads {
    fn balance_at(&self, account_id: &str, date: Date) -> AppResult<i64>;
    fn records(&self, account_id: &str, from: Date) -> AppResult<Vec<Record>>;
    fn closings(&self, account_id: &str) -> AppResult<Vec<Closing>>;
}

pub trait ReconciliationWrites {
    fn confirm_through(
        &self,
        account_id: &str,
        date: Date,
        balance: i64,
        now: i64,
    ) -> AppResult<()>;
    fn reopen(&self, account_id: &str, date: &str) -> AppResult<()>;
}

pub fn show(
    s: &(impl AccountBalances + ReconciliationReads + TransactionReads + RegionReads + ?Sized),
    id: &str,
    q: ReconciliationQuery,
    today: Date,
) -> AppResult<Reconciliation> {
    let account = accounts::find(s, id, today)?;
    let keel_balance = s.balance_at(id, q.date)?;
    let difference = q.balance.map(|s| s - keel_balance);
    let mut explanations = vec![];
    if let Some(d) = difference.filter(|d| *d != 0) {
        let from =
            q.date.checked_sub(60.days()).map_err(|_| AppError::Invalid(ErrorCode::InvalidDate))?;
        let tax = s.region()?.tax_on(account.currency);
        explanations = explain(d, q.date, &s.records(id, from)?, tax);
    }
    let ids: BTreeSet<&String> = explanations.iter().flat_map(|e| &e.ids).collect();
    let transactions =
        ids.into_iter().map(|i| transactions::find(s, i)).collect::<AppResult<_>>()?;
    let closings = s.closings(id)?;

    Ok(Reconciliation { keel_balance, difference, explanations, transactions, closings })
}

pub fn close(
    s: &(impl AccountBalances + ReconciliationReads + ReconciliationWrites + ?Sized),
    id: &str,
    d: NewClosing,
    today: Date,
    now: i64,
) -> AppResult<Account> {
    if d.date > today {
        return Err(AppError::Invalid(ErrorCode::FutureClosing));
    }
    accounts::find(s, id, today)?;
    if !close_if_balanced(s, id, d.date, d.balance, now)? {
        return Err(AppError::Invalid(ErrorCode::DifferenceRemains));
    }
    accounts::find(s, id, today)
}

/// Closes and confirms everything before it. Does nothing if the balance does not match.
pub fn close_if_balanced(
    s: &(impl ReconciliationReads + ReconciliationWrites + ?Sized),
    id: &str,
    date: Date,
    balance: i64,
    now: i64,
) -> AppResult<bool> {
    if s.balance_at(id, date)? != balance {
        return Ok(false);
    }
    s.confirm_through(id, date, balance, now)?;
    Ok(true)
}

/// Removes a closing. Transactions keep their confirmation.
pub fn reopen(
    s: &(impl AccountBalances + ReconciliationWrites + ?Sized),
    id: &str,
    date: &str,
    today: Date,
) -> AppResult<Account> {
    s.reopen(id, date)?;
    accounts::find(s, id, today)
}
