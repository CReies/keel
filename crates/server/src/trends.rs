//! Month by month: what came in, what was spent and what everything was worth at the end.

use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::investments;
use crate::{AppState, transactions};
use axum::{
    Json,
    extract::{Query, State},
};
use jiff::{ToSpan, civil::Date};
use keel_core::money::{Currency, sum};
use rusqlite::{Connection, params};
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
#[ts(export)]
pub struct CurrencyTrend {
    pub currency: Currency,
    /// Up to twelve, in order, from the first one with transactions.
    pub months: Vec<MonthTrend>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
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

pub async fn show(
    State(e): State<AppState>,
    Query(q): Query<TrendQuery>,
) -> ApiResult<Json<Vec<CurrencyTrend>>> {
    let today = e.clock.today();
    let month = q.month.unwrap_or(today).min(today);
    transactions::check_date(month)?;
    e.db.read(move |c| Ok(Json(trends(c, month.first_of_month(), today)?))).await
}

fn trends(c: &Connection, last: Date, today: Date) -> ApiResult<Vec<CurrencyTrend>> {
    let start = last
        .checked_sub((MONTHS - 1).months())
        .map_err(|_| ApiError::Invalid(ErrorCode::InvalidDate))?;
    let end = last.last_of_month().min(today);
    let flows = flows(c, start, end)?;
    let balances = balances(c, end)?;
    let mut holders: HashMap<String, String> = HashMap::new();
    let mut s = c.prepare_cached("SELECT id, currency FROM accounts")?;
    for row in s.query_map([], |f| Ok((f.get(0)?, f.get(1)?)))? {
        let (id, currency) = row?;
        holders.insert(id, currency);
    }

    let mut list: Vec<CurrencyTrend> = vec![];
    for currency in [Currency::Cop, Currency::Usd, Currency::Eur] {
        let own: Vec<_> = balances.iter().filter(|b| b.currency == currency.code()).collect();
        let Some(first) = own.first() else { continue };
        list.push(CurrencyTrend { currency, months: vec![] });
        let months = &mut list.last_mut().ok_or_else(|| ApiError::Internal("trend".into()))?.months;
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
        let extra = investments::revaluations(c, None, from.last_of_month().min(end))?;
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

/// Income and expenses by currency and month, with the same rules as the summary.
fn flows(c: &Connection, from: Date, to: Date) -> ApiResult<HashMap<(String, String), (i64, i64)>> {
    Ok(c.prepare_cached(
        "SELECT a.currency, substr(m.date, 1, 7),
                coalesce(sum(p.amount) FILTER (WHERE m.kind = 'income'), 0),
                coalesce(-sum(p.amount) FILTER (WHERE m.kind <> 'income'), 0)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND (m.kind IN ('income','expense') OR p.role = 'gmf')
           AND m.date BETWEEN ?1 AND ?2
         GROUP BY 1, 2",
    )?
    .query_map(params![from.to_string(), to.to_string()], |f| {
        Ok(((f.get(0)?, f.get(1)?), (f.get(2)?, f.get(3)?)))
    })?
    .collect::<Result<_, _>>()?)
}

struct Moved {
    currency: String,
    month: String,
    amount: i64,
}

/// How much the balances moved each month since the beginning, in order.
fn balances(c: &Connection, to: Date) -> ApiResult<Vec<Moved>> {
    Ok(c.prepare_cached(
        "SELECT a.currency, substr(coalesce(p.date, m.date), 1, 7), sum(p.amount)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND coalesce(p.date, m.date) <= ?1
         GROUP BY 1, 2 ORDER BY 1, 2",
    )?
    .query_map([to.to_string()], |f| {
        Ok(Moved { currency: f.get(0)?, month: f.get(1)?, amount: f.get(2)? })
    })?
    .collect::<Result<_, _>>()?)
}
