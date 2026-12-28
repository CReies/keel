//! What is invested. The entries of an investment account are only the money that goes in and out
//! of it: its cash and its value are calculated from what it holds.

pub mod assets;
pub mod cdts;

use crate::accounts::{self, Account, AccountKind, NewAccount};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::{check_date, check_id};
use crate::prices::{self, ExchangeRate};
use crate::transactions::{self, TransactionInput};
use assets::AssetView;
use cdts::CdtView;
use jiff::civil::Date;
use keel_domain::money::{Currency, sum};
use keel_domain::transactions::TransactionKind;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use ts_rs::TS;

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Portfolio {
    pub accounts: Vec<InvestmentAccount>,
    pub totals: Vec<InvestmentTotal>,
    /// The ones in force today.
    pub rates: Vec<ExchangeRate>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct InvestmentAccount {
    pub id: String,
    pub name: String,
    pub currency: Currency,
    pub value: i64,
    /// What is not invested in anything.
    pub cash: i64,
    /// Since the beginning, with what was already sold or ended.
    pub gain: i64,
    pub cdts: Vec<CdtView>,
    pub assets: Vec<AssetView>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct InvestmentTotal {
    pub currency: Currency,
    pub value: i64,
    pub gain: i64,
}

/// Where something is held: an investment account, or the name of a new one.
#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export)]
pub struct Place {
    pub account_id: String,
    /// Creates the account if it does not exist.
    #[serde(default)]
    #[ts(optional = nullable)]
    pub name: Option<String>,
    #[serde(default)]
    #[ts(optional = nullable)]
    pub currency: Option<Currency>,
}

impl Place {
    /// The identifier of the account, ready to use.
    fn open(&self, c: &dyn Writing, date: Date, today: Date, now: i64) -> AppResult<Account> {
        let id = check_id(&self.account_id)?;
        let exists = c.has_account(&id)?;
        if let (false, Some(name)) = (exists, &self.name) {
            let account = NewAccount {
                id: id.clone(),
                name: name.clone(),
                kind: AccountKind::Investment,
                currency: self.currency.map_or_else(|| Ok(c.region()?.currency), AppResult::Ok)?,
                charges_gmf: false,
                opening_balance: 0,
                opening_date: date,
            };
            accounts::insert(c, &account, now)?;
        }
        holder(c, &id, today)
    }
}

/// An investment account that is not archived.
fn holder(c: &dyn Writing, id: &str, today: Date) -> AppResult<Account> {
    let account = accounts::find(c, id, today)?;
    if account.kind != AccountKind::Investment {
        return Err(AppError::Invalid(ErrorCode::NotAnInvestment));
    }
    if account.archived {
        return Err(AppError::Invalid(ErrorCode::AccountArchived));
    }
    Ok(account)
}

pub fn portfolio(c: &dyn Reading, today: Date) -> AppResult<Portfolio> {
    let mut cdts = group(cdts::views(c, None, today)?, |x| &x.account_id);
    let mut assets = group(assets::views(c, None, today)?, |x| &x.account_id);
    let mut accounts = vec![];
    let mut totals: Vec<InvestmentTotal> = vec![];
    for a in accounts::all(c, today)? {
        if a.kind != AccountKind::Investment || a.archived {
            continue;
        }
        let cdts = cdts.remove(&a.id).unwrap_or_default();
        let assets = assets.remove(&a.id).unwrap_or_default();
        let flows = cdts.iter().map(|x| x.cash).chain(assets.iter().map(|x| x.cash));
        let cash = sum(flows.chain([a.balance]))?;
        let gain = sum(cdts.iter().map(|x| x.earned.net).chain(assets.iter().map(|x| x.gain)))?;
        match totals.iter_mut().find(|t| t.currency == a.currency) {
            Some(t) => {
                t.value = sum([t.value, a.value])?;
                t.gain = sum([t.gain, gain])?;
            }
            None => totals.push(InvestmentTotal { currency: a.currency, value: a.value, gain }),
        }
        accounts.push(InvestmentAccount {
            id: a.id,
            name: a.name,
            currency: a.currency,
            value: a.value,
            cash,
            gain,
            cdts,
            assets,
        });
    }
    let main = c.region()?.currency;
    totals.sort_by_key(|t| t.currency != main);
    Ok(Portfolio { accounts, totals, rates: prices::all_rates(c, today)? })
}

fn group<T>(list: Vec<T>, key: impl Fn(&T) -> &String) -> HashMap<String, Vec<T>> {
    let mut groups: HashMap<String, Vec<T>> = HashMap::new();
    for x in list {
        groups.entry(key(&x).clone()).or_default().push(x);
    }
    groups
}

/// How much each account is worth above or below the sum of its entries on a day, today or before.
pub fn revaluations(
    c: &dyn Reading,
    account: Option<&str>,
    today: Date,
) -> AppResult<HashMap<String, i64>> {
    let mut all: HashMap<String, i64> = HashMap::new();
    let opened = cdts::views(c, account, today)?.into_iter().filter(|x| x.terms.opened <= today);
    let cdts = opened.map(|x| (x.account_id, x.cash, x.value));
    let assets =
        assets::views(c, account, today)?.into_iter().map(|x| (x.account_id, x.cash, x.value));
    for (id, cash, value) in cdts.chain(assets) {
        let total = all.entry(id).or_default();
        *total = sum([*total, cash, value])?;
    }
    Ok(all)
}

/// Money that goes from one account to another because of an investment.
struct Move<'a> {
    /// Created by the device: repeating the request does not move it twice.
    id: &'a str,
    date: Date,
    from: &'a str,
    to: &'a str,
    amount: i64,
    charges_gmf: bool,
    description: String,
}

/// Records the transfer. `bank` is the account of the two whose statements may already bring it.
fn transfer(c: &dyn Writing, m: Move, bank: &str, now: i64) -> AppResult<String> {
    let id = check_id(m.id)?;
    let investment = if bank == m.from { m.to } else { m.from };
    let seen = if bank == m.from { -m.amount } else { m.amount };
    let already = c.recorded_transfer(bank, seen, investment, m.date)?;
    if let Some(date) = already {
        return Err(AppError::Conflict(ErrorCode::MoneyAlreadyRecorded { date }));
    }
    let input = TransactionInput {
        to_account_id: Some(m.to.to_owned()),
        description: m.description,
        charges_gmf: m.charges_gmf,
        ..TransactionInput::new(
            id.clone(),
            m.date,
            TransactionKind::Transfer,
            m.from.to_owned(),
            m.amount,
        )
    };
    transactions::record(c, &input, now)?;
    Ok(id)
}

/// Takes back a transfer recorded from here, if it is still there.
fn take_back(c: &dyn Writing, id: Option<&str>, now: i64) -> AppResult<()> {
    c.take_back_transfer(id, now)
}

fn check_name(name: &str) -> AppResult<String> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > 80 {
        return Err(AppError::Invalid(ErrorCode::NameLength));
    }
    Ok(name.to_owned())
}

/// Investments are recorded once they happened.
fn check_past(date: Date, today: Date) -> AppResult<()> {
    check_date(date)?;
    if date > today {
        return Err(AppError::Invalid(ErrorCode::FutureInvestment));
    }
    Ok(())
}

pub trait InvestmentReads {
    fn recorded_transfer(
        &self,
        bank: &str,
        seen: i64,
        investment: &str,
        date: Date,
    ) -> AppResult<Option<String>>;
}

pub trait InvestmentWrites {
    fn take_back_transfer(&self, id: Option<&str>, now: i64) -> AppResult<()>;
}

use crate::{Reading, Writing};
