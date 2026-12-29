use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::{check_id, check_name};
use crate::language::LanguageReads;
use crate::region::RegionReads;
use crate::transactions::{self, Recording, TransactionInput};
use jiff::civil::Date;
use keel_domain::{
    loans::LoanDirection,
    money::{Currency, sum},
    transactions::TransactionKind,
};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "accounts/")]
pub enum AccountKind {
    Bank,
    Wallet,
    Cash,
    Platform,
    Card,
    /// CDT, funds and stocks.
    Investment,
    /// Given or received. It is only created and edited from the loans.
    Loan,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "accounts/")]
pub struct Account {
    pub id: String,
    pub name: String,
    pub kind: AccountKind,
    pub loan: Option<LoanDirection>,
    pub currency: Currency,
    pub charges_gmf: bool,
    pub archived: bool,
    pub version: i64,
    /// Sum of its entries up to today, in cents.
    pub balance: i64,
    /// What it is worth today. It only differs from the balance in an investment.
    pub value: i64,
    pub transactions: i64,
    pub closed_until: Option<String>,
    /// How much the balance moved as of the last closing date. Zero if nothing earlier changed.
    pub closed_change: i64,
}

#[derive(Clone, Deserialize, TS)]
#[ts(export, export_to = "accounts/")]
pub struct NewAccount {
    pub id: String,
    pub name: String,
    pub kind: AccountKind,
    pub currency: Currency,
    pub charges_gmf: bool,
    pub opening_balance: i64,
    #[ts(type = "string")]
    pub opening_date: Date,
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "accounts/")]
pub struct AccountEdit {
    pub version: i64,
    pub name: String,
    pub kind: AccountKind,
    pub charges_gmf: bool,
    pub archived: bool,
}

pub trait AccountWrites {
    fn add_account(&self, d: &NewAccount, name: &str, charges_gmf: bool) -> AppResult<()>;
    fn edit_account(
        &self,
        id: &str,
        d: &AccountEdit,
        name: &str,
        charges_gmf: bool,
    ) -> AppResult<()>;
    fn release_shares(&self, id: &str) -> AppResult<()>;
}

pub trait AccountBalances {
    fn has_account(&self, id: &str) -> AppResult<bool>;
    fn accounts(&self, today: Date, id: Option<&str>) -> AppResult<Vec<Account>>;
    fn revaluations(&self, id: Option<&str>, today: Date) -> AppResult<HashMap<String, i64>>;
    fn account_total(&self, id: &str) -> AppResult<i64>;
    fn has_investments(&self, id: &str) -> AppResult<bool>;
}

pub fn find(s: &(impl AccountBalances + ?Sized), id: &str, today: Date) -> AppResult<Account> {
    let mut accounts = s.accounts(today, Some(id))?;
    let mut account = accounts.pop().ok_or(AppError::NotFound(ErrorCode::AccountNotFound))?;
    if account.kind == AccountKind::Investment {
        revalue(s, std::slice::from_mut(&mut account), Some(id), today)?;
    }
    Ok(account)
}

pub fn all(s: &(impl AccountBalances + ?Sized), today: Date) -> AppResult<Vec<Account>> {
    let mut list = s.accounts(today, None)?;
    revalue(s, &mut list, None, today)?;
    Ok(list)
}

fn revalue(
    s: &(impl AccountBalances + ?Sized),
    list: &mut [Account],
    id: Option<&str>,
    today: Date,
) -> AppResult<()> {
    let extra = s.revaluations(id, today)?;
    for account in list {
        account.value = sum([account.balance, extra.get(&account.id).copied().unwrap_or(0)])?;
    }
    Ok(())
}

pub fn create(
    s: &(impl Recording + AccountBalances + AccountWrites + LanguageReads + ?Sized),
    mut d: NewAccount,
    today: Date,
    now: i64,
) -> AppResult<Account> {
    d.id = check_id(&d.id)?;
    if d.kind == AccountKind::Loan {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }
    if !s.has_account(&d.id)? {
        insert(s, &d, now)?;
    }
    find(s, &d.id, today)
}

/// Creates the account and its opening balance. Must run inside a transaction.
pub fn insert(
    s: &(impl Recording + AccountWrites + LanguageReads + ?Sized),
    d: &NewAccount,
    now: i64,
) -> AppResult<()> {
    let name = check_name(&d.name)?;
    s.add_account(d, &name, d.charges_gmf && d.currency == s.region()?.tax_currency())?;
    // The opening shares its identifier with its account: there is only one, even if it is zero.
    let opening = TransactionInput {
        description: s.language()?.say("Saldo inicial").into(),
        ..TransactionInput::new(
            d.id.clone(),
            d.opening_date,
            TransactionKind::Opening,
            d.id.clone(),
            d.opening_balance,
        )
    };
    transactions::record(s, &opening, now)
}

pub fn edit(
    s: &(impl AccountBalances + AccountWrites + RegionReads + ?Sized),
    id: &str,
    d: &AccountEdit,
    today: Date,
) -> AppResult<Account> {
    let name = check_name(&d.name)?;
    let current = find(s, id, today)?;
    if current.version != d.version {
        return Err(AppError::Conflict(ErrorCode::AccountChanged));
    }
    if (d.kind == AccountKind::Loan) != (current.kind == AccountKind::Loan) {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }
    let total = s.account_total(id)?;
    let holds = s.has_investments(id)?;
    if holds && d.kind != AccountKind::Investment {
        return Err(AppError::Invalid(ErrorCode::AccountHasInvestments));
    }
    // What was gained makes the entries of an investment not add up to zero.
    let has_money = current.value != 0 || (!holds && total != 0);
    if d.archived && !current.archived && has_money {
        return Err(AppError::Invalid(ErrorCode::AccountHasBalance));
    }
    let charges_gmf = d.charges_gmf && current.currency == s.region()?.tax_currency();
    s.edit_account(id, d, &name, charges_gmf)?;
    if d.archived || d.kind == AccountKind::Card {
        s.release_shares(id)?;
    }
    find(s, id, today)
}
