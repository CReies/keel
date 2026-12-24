//! How much can be spent each month in a category. Only what the user decides: it moves no money.

use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::prices::stored_date;
use crate::summary::{self, AverageExpense, DateRange};
use crate::transactions::check_date;
use crate::web::JsonBody;
use crate::{AppState, categories};
use axum::{
    Json,
    extract::{Query, State},
};
use jiff::civil::Date;
use keel_core::budget::{Line, fits, plan};
use keel_core::money::{Currency, MAX_AMOUNT};
use keel_core::transaction::TransactionKind;
use rusqlite::{Connection, params};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeSet, HashMap};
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

/// The limits in force in a month.
fn limits(c: &Connection, currency: Currency, month: Date) -> ApiResult<HashMap<String, i64>> {
    // With max(), SQLite takes the other columns from the row of the latest month.
    let mut s = c.prepare_cached(
        "SELECT category_id, amount, max(month) FROM budgets
         WHERE currency = ?1 AND month <= ?2 GROUP BY category_id",
    )?;
    let rows = s.query_map([currency.code(), &month.to_string()], |f| {
        Ok((f.get::<_, String>(0)?, f.get::<_, Option<i64>>(1)?))
    })?;
    let mut all = HashMap::new();
    for r in rows {
        if let (id, Some(amount)) = r? {
            all.insert(id, amount);
        }
    }
    Ok(all)
}

fn lines(
    c: &Connection,
    limits: &HashMap<String, i64>,
    spent: &HashMap<String, i64>,
) -> ApiResult<Vec<Line>> {
    let all = categories::list_all(c)?.into_iter();
    Ok(all
        .map(|k| Line {
            limit: limits.get(&k.id).copied(),
            spent: spent.get(&k.id).copied().unwrap_or(0),
            parent: k.parent_id,
            id: k.id,
        })
        .collect())
}

pub async fn show(
    State(e): State<AppState>,
    Query(q): Query<MonthQuery>,
) -> ApiResult<Json<BudgetMonth>> {
    let today = e.clock.today();
    e.db.read(move |c| Ok(Json(build(c, q.month.unwrap_or(today), today)?))).await
}

pub(crate) fn build(c: &Connection, month: Date, today: Date) -> ApiResult<BudgetMonth> {
    check_date(month)?;
    let (period, previous) =
        summary::periods(month, today).map_err(|_| ApiError::Invalid(ErrorCode::InvalidDate))?;
    let expenses = summary::by_currency(c, &period, &previous)?;
    let mut currencies = vec![];
    for currency in [Currency::Cop, Currency::Usd, Currency::Eur] {
        let limits = limits(c, currency, period.from)?;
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
        let p = plan(&lines(c, &limits, &spent)?);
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
    Ok(BudgetMonth { period, days_left, currencies, averages: summary::averages(c, today)? })
}

/// From a month on, the subcategories have to fit in the budget of their parent.
pub fn check_fit(c: &Connection, from: Date) -> ApiResult<()> {
    for currency in [Currency::Cop, Currency::Usd, Currency::Eur] {
        // A limit changed for later also has to fit.
        let mut months = BTreeSet::from([from]);
        let mut s = c.prepare_cached(
            "SELECT DISTINCT month FROM budgets WHERE currency = ?1 AND month > ?2",
        )?;
        for later in s.query_map([currency.code(), &from.to_string()], |f| f.get::<_, String>(0))? {
            months.insert(stored_date(&later?)?);
        }
        for m in months {
            if !fits(&lines(c, &limits(c, currency, m)?, &HashMap::new())?) {
                return Err(ApiError::Invalid(ErrorCode::BudgetExceedsParent));
            }
        }
    }
    Ok(())
}

/// Saves the limit from a month on. Repeating it changes nothing.
pub async fn set(
    State(e): State<AppState>,
    JsonBody(d): JsonBody<BudgetInput>,
) -> ApiResult<Json<BudgetMonth>> {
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
        categories::validate(c, &d.category_id, TransactionKind::Expense)?;
        c.execute(
            "INSERT INTO budgets VALUES (?1, ?2, ?3, ?4)
             ON CONFLICT DO UPDATE SET amount = excluded.amount",
            params![d.category_id, d.currency.code(), month.to_string(), d.amount],
        )?;
        check_fit(c, month)?;
        Ok(Json(build(c, month, today)?))
    })
    .await
}
