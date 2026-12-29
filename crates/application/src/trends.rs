//! Month by month: what came in, what was spent and what everything was worth at the end.

use crate::accounts::AccountBalances;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use crate::region::RegionReads;
use jiff::{ToSpan, civil::Date};
use keel_domain::money::{Currency, sum};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use ts_rs::TS;

const MONTHS: i32 = 12;

#[derive(Deserialize)]
pub struct TrendQuery {
    /// Any day of the last month. Without a value, the current one.
    month: Option<Date>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "dashboard/")]
pub struct CurrencyTrend {
    pub currency: Currency,
    /// Up to twelve, in order, from the first one with transactions.
    pub months: Vec<MonthTrend>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "dashboard/")]
pub struct MonthTrend {
    #[ts(type = "string")]
    pub from: Date,
    /// The last day of the month, or today in the current one.
    #[ts(type = "string")]
    pub to: Date,
    pub income: i64,
    pub expenses: i64,
    /// Accounts and investments minus debts on the last day, in this currency.
    pub worth: i64,
}

pub struct Moved {
    pub currency: String,
    pub month: String,
    pub amount: i64,
}

pub type Flows = HashMap<(String, String), (i64, i64)>;
pub trait TrendReads {
    fn flows(&self, from: Date, to: Date) -> AppResult<Flows>;
    fn balances(&self, to: Date) -> AppResult<Vec<Moved>>;
    fn holders(&self) -> AppResult<HashMap<String, String>>;
}

pub fn trends(
    s: &(impl TrendReads + AccountBalances + RegionReads + ?Sized),
    q: TrendQuery,
    today: Date,
) -> AppResult<Vec<CurrencyTrend>> {
    let month = q.month.unwrap_or(today).min(today);
    check_date(month)?;
    let last = month.first_of_month();
    let start = last
        .checked_sub((MONTHS - 1).months())
        .map_err(|_| AppError::Invalid(ErrorCode::InvalidDate))?;
    let end = last.last_of_month().min(today);
    let flows = s.flows(start, end)?;
    let balances = s.balances(end)?;
    let holders = s.holders()?;
    let mut list: Vec<CurrencyTrend> = vec![];
    let main = s.region()?.currency;
    let mut held: Vec<_> =
        balances.iter().filter_map(|b| Currency::from_code(&b.currency)).collect();
    held.sort_by_key(|c| c.turn(main));
    held.dedup();
    for currency in held {
        let own: Vec<_> = balances.iter().filter(|b| b.currency == currency.code()).collect();
        let Some(first) = own.first() else { continue };
        list.push(CurrencyTrend { currency, months: vec![] });
        let months = &mut list.last_mut().ok_or_else(|| AppError::Internal("trend".into()))?.months;
        for n in 0..MONTHS {
            let from = start.saturating_add(n.months());
            let key = month_key(from);
            if key < first.month {
                continue;
            }
            let to = from.last_of_month().min(end);
            let (income, expenses) =
                flows.get(&(currency.code().to_owned(), key.clone())).copied().unwrap_or_default();
            let worth = sum(own.iter().filter(|b| b.month <= key).map(|b| b.amount))?;
            months.push(MonthTrend { from, to, income, expenses, worth });
        }
    }
    // Investments are worth more or less than the money put in them.
    for n in 0..MONTHS {
        let from = start.saturating_add(n.months());
        let extra = s.revaluations(None, from.last_of_month().min(end))?;
        for t in &mut list {
            if let Some(m) = t.months.iter_mut().find(|m| m.from == from) {
                let own = extra
                    .iter()
                    .filter(|(id, _)| holders.get(*id).is_some_and(|k| k == t.currency.code()));
                m.worth = sum(own.map(|(_, v)| *v).chain([m.worth]))?;
            }
        }
    }
    list.retain(|t| !t.months.is_empty());
    Ok(list)
}

fn month_key(d: Date) -> String {
    d.strftime("%Y-%m").to_string()
}
