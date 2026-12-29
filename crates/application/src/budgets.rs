//! How much can be spent each month in a category. Only what the user decides: it moves no money.

use crate::categories::{self, Category, CategoryReads};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use crate::region::RegionReads;
use crate::summary::{self, AverageExpense, DateRange, SummaryReads};
use jiff::civil::Date;
use keel_domain::budgets::{Line, fits, plan};
use keel_domain::money::{Currency, MAX_AMOUNT};
use keel_domain::transactions::TransactionKind;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeSet, HashMap};
use ts_rs::TS;

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "budgets/")]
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
#[ts(export, export_to = "budgets/")]
pub struct BudgetLine {
    pub category_id: String,
    pub limit: i64,
    /// With its subcategories.
    pub spent: i64,
    /// Part of the budget of its parent: it does not add to the total.
    pub inside: bool,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "budgets/")]
pub struct CurrencyBudget {
    pub currency: Currency,
    pub lines: Vec<BudgetLine>,
    pub limit: i64,
    pub spent: i64,
    /// Spent in categories without a budget.
    pub outside: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "budgets/")]
pub struct BudgetMonth {
    pub period: DateRange,
    /// Days left in the month, with today. Zero if it already ended.
    pub days_left: i32,
    pub currencies: Vec<CurrencyBudget>,
    /// What is spent in each category, to know where to start.
    pub averages: Vec<AverageExpense>,
}

pub trait BudgetReads {
    /// Those that ever had a limit.
    fn budget_currencies(&self) -> AppResult<Vec<Currency>>;
    /// The limits in force in a month, by category.
    fn limits(&self, currency: Currency, month: Date) -> AppResult<HashMap<String, i64>>;
    /// The months after one in which some limit changes.
    fn later_changes(&self, currency: Currency, after: Date) -> AppResult<Vec<Date>>;
}

pub trait BudgetWrites {
    /// From that month on. Empty: there is no longer a limit.
    fn set_limit(
        &self,
        category: &str,
        currency: Currency,
        month: Date,
        amount: Option<i64>,
    ) -> AppResult<()>;
}

/// The categories, with their limit and what was spent in them.
fn lines(
    categories: Vec<Category>,
    limits: &HashMap<String, i64>,
    spent: &HashMap<String, i64>,
) -> Vec<Line> {
    let line = |k: Category| Line {
        limit: limits.get(&k.id).copied(),
        spent: spent.get(&k.id).copied().unwrap_or(0),
        parent: k.parent_id,
        id: k.id,
    };
    categories.into_iter().map(line).collect()
}

/// From a month on, the subcategories have to fit in the budget of their parent.
pub fn check_fit(s: &(impl CategoryReads + BudgetReads + ?Sized), from: Date) -> AppResult<()> {
    for currency in s.budget_currencies()? {
        // A limit changed for later also has to fit.
        let mut months = BTreeSet::from([from]);
        months.extend(s.later_changes(currency, from)?);
        for month in months {
            let limits = s.limits(currency, month)?;
            if !fits(&lines(s.categories()?, &limits, &HashMap::new())) {
                return Err(AppError::Invalid(ErrorCode::BudgetExceedsParent));
            }
        }
    }
    Ok(())
}

pub fn month(
    s: &(impl CategoryReads + BudgetReads + SummaryReads + RegionReads + ?Sized),
    month: Date,
    today: Date,
) -> AppResult<BudgetMonth> {
    check_date(month)?;
    let (period, previous) =
        summary::periods(month, today).map_err(|_| AppError::Invalid(ErrorCode::InvalidDate))?;
    let expenses = s.by_currency(&period, &previous)?;
    let mut currencies = vec![];
    let main = s.region()?.currency;
    let mut budgeted = s.budget_currencies()?;
    budgeted.sort_by_key(|c| c.turn(main));
    for currency in budgeted {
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
    Ok(BudgetMonth { period, days_left, currencies, averages: summary::averages(s, today)? })
}

/// Saves the limit from a month on. Repeating it changes nothing.
pub fn set(
    s: &(impl CategoryReads + BudgetReads + BudgetWrites + SummaryReads + RegionReads + ?Sized),
    d: &BudgetInput,
    today: Date,
) -> AppResult<BudgetMonth> {
    check_date(d.from)?;
    if d.amount.is_some_and(|a| a <= 0) {
        return Err(AppError::Invalid(ErrorCode::AmountNotPositive));
    }
    if d.amount.is_some_and(|a| a > MAX_AMOUNT) {
        return Err(AppError::Invalid(ErrorCode::AmountTooLarge));
    }
    let from = d.from.first_of_month();
    categories::validate(s, &d.category_id, TransactionKind::Expense)?;
    s.set_limit(&d.category_id, d.currency, from, d.amount)?;
    check_fit(s, from)?;
    month(s, from, today)
}
