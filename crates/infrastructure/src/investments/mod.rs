//! What is invested. The entries of an investment account are only the money that goes in and out
//! of it: its cash and its value are calculated from what it holds.

pub mod assets;
pub mod cdts;

use crate::AppState;
use crate::accounts::{self, Account, AccountKind, NewAccount};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::prices::{self, ExchangeRate};
use crate::sqlite::Sqlite;
use assets::AssetView;
use axum::Json;
use cdts::CdtView;
use jiff::{ToSpan, civil::Date};
use keel_application::input::{check_date, check_id};
use keel_application::transactions::{self, TransactionInput};
use keel_domain::money::{Currency, sum};
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, params};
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
    fn open(&self, c: &Connection, date: Date, today: Date, now: i64) -> ApiResult<Account> {
        let id = check_id(&self.account_id)?;
        let exists = c.prepare_cached("SELECT 1 FROM accounts WHERE id = ?1")?.exists([&id])?;
        if let (false, Some(name)) = (exists, &self.name) {
            let account = NewAccount {
                id: id.clone(),
                name: name.clone(),
                kind: AccountKind::Investment,
                currency: self.currency.unwrap_or(Currency::Cop),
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
fn holder(c: &Connection, id: &str, today: Date) -> ApiResult<Account> {
    let account = accounts::find(c, id, today)?;
    if account.kind != AccountKind::Investment {
        return Err(ApiError::Invalid(ErrorCode::NotAnInvestment));
    }
    if account.archived {
        return Err(ApiError::Invalid(ErrorCode::AccountArchived));
    }
    Ok(account)
}

pub async fn list(e: AppState) -> ApiResult<Json<Portfolio>> {
    let today = e.clock.today();
    e.db.read(move |c| Ok(Json(portfolio(c, today)?))).await
}

fn portfolio(c: &Connection, today: Date) -> ApiResult<Portfolio> {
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
    totals.sort_by_key(|t| t.currency != Currency::Cop);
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
    c: &Connection,
    account: Option<&str>,
    today: Date,
) -> ApiResult<HashMap<String, i64>> {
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

/// Whether the account holds or held something: then it cannot stop being an investment.
pub fn is_holder(c: &Connection, account: &str) -> ApiResult<bool> {
    Ok(c.prepare_cached(
        "SELECT 1 FROM cdts WHERE account_id = ?1 UNION ALL SELECT 1 FROM assets WHERE account_id = ?1",
    )?
    .exists([account])?)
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
fn transfer(c: &Connection, m: Move, bank: &str, now: i64) -> ApiResult<String> {
    let id = check_id(m.id)?;
    let investment = if bank == m.from { m.to } else { m.from };
    let seen = if bank == m.from { -m.amount } else { m.amount };
    let near = |days: i64| m.date.saturating_add(days.days()).to_string();
    let already: Option<String> = c
        .prepare_cached(
            "SELECT min(m.date) FROM transactions m JOIN entries p ON p.transaction_id = m.id
             WHERE m.deleted_at IS NULL AND p.account_id = ?1 AND p.role = 'main' AND p.amount = ?2
               AND coalesce(p.date, m.date) BETWEEN ?3 AND ?4
               AND (m.kind IN ('income','expense') OR (m.kind = 'transfer' AND EXISTS (
                     SELECT 1 FROM entries o WHERE o.transaction_id = m.id AND o.account_id = ?5)))
               AND NOT EXISTS (SELECT 1 FROM cdts WHERE m.id IN (transaction_id, closed_transaction_id))
               AND NOT EXISTS (SELECT 1 FROM cdt_payments WHERE transaction_id = m.id)",
        )?
        .query_row(params![bank, seen, near(-5), near(5), investment], |f| f.get(0))?;
    if let Some(date) = already {
        return Err(ApiError::Conflict(ErrorCode::MoneyAlreadyRecorded { date }));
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
    transactions::record(&Sqlite(c), &input, now)?;
    Ok(id)
}

/// Takes back a transfer recorded from here, if it is still there.
fn take_back(c: &Connection, id: Option<&str>, now: i64) -> ApiResult<()> {
    c.prepare_cached(
        "UPDATE transactions SET deleted_at = ?2, updated_at = ?2, version = version + 1
         WHERE id = ?1 AND deleted_at IS NULL",
    )?
    .execute(params![id, now])?;
    Ok(())
}

fn check_name(name: &str) -> ApiResult<String> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > 80 {
        return Err(ApiError::Invalid(ErrorCode::NameLength));
    }
    Ok(name.to_owned())
}

/// Investments are recorded once they happened.
fn check_past(date: Date, today: Date) -> ApiResult<()> {
    check_date(date)?;
    if date > today {
        return Err(ApiError::Invalid(ErrorCode::FutureInvestment));
    }
    Ok(())
}
