//! How much can be spent each month in a category. Only what the user decides: it moves no money.

use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::transactions::check_date;
use crate::web::JsonBody;
use axum::{Json, extract::Query};
use jiff::civil::Date;
use keel_application::budgets::{BudgetReads, check_fit, lines};
use keel_application::categories::{self, CategoryReads};
use keel_application::summary::{self, AverageExpense, DateRange, SummaryReads};
use keel_domain::budgets::plan;
use keel_domain::money::{Currency, MAX_AMOUNT};
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, params};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use ts_rs::TS;

#[derive(Deserialize)]
pub struct MonthQuery {
    /// Any day of the requested month. Without a value, the current month.
    month: Option<Date>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct BudgetInput {
    pub category_id: String,
    pub currency: Currency,
    /// Any day of the month from which it applies. The earlier ones keep theirs.
    #[ts(type = "string")]
    pub from: Date,
    /// Empty: from then on there is no budget.
    pub amount: Option<i64>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct BudgetLine {
    pub category_id: String,
    pub limit: i64,
    /// With its subcategories.
    pub spent: i64,
    /// Part of the budget of its parent: it does not add to the total.
    pub inside: bool,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct CurrencyBudget {
    pub currency: Currency,
    pub lines: Vec<BudgetLine>,
    pub limit: i64,
    pub spent: i64,
    /// Spent in categories without a budget.
    pub outside: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct BudgetMonth {
    pub period: DateRange,
    /// Days left in the month, with today. Zero if it already ended.
    pub days_left: i32,
    pub currencies: Vec<CurrencyBudget>,
    /// What is spent in each category, to know where to start.
    pub averages: Vec<AverageExpense>,
}

pub async fn show(e: AppState, Query(q): Query<MonthQuery>) -> ApiResult<Json<BudgetMonth>> {
    let today = e.clock.today();
    e.db.read(move |c| Ok(Json(build(c, q.month.unwrap_or(today), today)?))).await
}

pub(crate) fn build(c: &Connection, month: Date, today: Date) -> ApiResult<BudgetMonth> {
    check_date(month)?;
    let (period, previous) =
        summary::periods(month, today).map_err(|_| ApiError::Invalid(ErrorCode::InvalidDate))?;
    let s = Sqlite(c);
    let expenses = s.by_currency(&period, &previous)?;
    let mut currencies = vec![];
    for currency in [Currency::Cop, Currency::Usd, Currency::Eur] {
        let limits = s.limits(currency, period.from)?;
        if limits.is_empty() {
            continue;
        }
        let own = expenses.iter().find(|x| x.currency == currency);
        let mut spent = HashMap::new();
        let mut uncategorized = 0;
        for x in own.map(|x| x.categories.as_slice()).unwrap_or_default() {
            match &x.category_id {
                Some(id) => _ = spent.insert(id.clone(), x.total),
                None => uncategorized = x.total,
            }
        }
        let p = plan(&lines(s.categories()?, &limits, &spent));
        currencies.push(CurrencyBudget {
            currency,
            limit: p.limit,
            spent: p.spent,
            outside: p.outside.saturating_add(uncategorized),
            lines: p
                .lines
                .into_iter()
                .map(|l| BudgetLine {
                    category_id: l.id,
                    limit: l.limit,
                    spent: l.spent,
                    inside: l.inside,
                })
                .collect(),
        });
    }
    let last = period.from.last_of_month();
    let days_left = if (period.from..=last).contains(&today) {
        i32::from(last.day()) - i32::from(today.day()) + 1
    } else {
        0
    };
    Ok(BudgetMonth { period, days_left, currencies, averages: summary::averages(&s, today)? })
}

/// Saves the limit from a month on. Repeating it changes nothing.
pub async fn set(e: AppState, JsonBody(d): JsonBody<BudgetInput>) -> ApiResult<Json<BudgetMonth>> {
    let today = e.clock.today();
    check_date(d.from)?;
    if d.amount.is_some_and(|a| a <= 0) {
        return Err(ApiError::Invalid(ErrorCode::AmountNotPositive));
    }
    if d.amount.is_some_and(|a| a > MAX_AMOUNT) {
        return Err(ApiError::Invalid(ErrorCode::AmountTooLarge));
    }
    let month = d.from.first_of_month();
    e.db.write(move |c| {
        categories::validate(&Sqlite(c), &d.category_id, TransactionKind::Expense)?;
        c.execute(
            "INSERT INTO budgets VALUES (?1, ?2, ?3, ?4)
             ON CONFLICT DO UPDATE SET amount = excluded.amount",
            params![d.category_id, d.currency.code(), month.to_string(), d.amount],
        )?;
        check_fit(&Sqlite(c), month)?;
        Ok(Json(build(c, month, today)?))
    })
    .await
}
