//! How much can be spent each month in a category. Only what the user decides: it moves no money.

use crate::categories::{Category, CategoryReads};
use crate::error::{AppError, AppResult, ErrorCode};
use jiff::civil::Date;
use keel_domain::budgets::{Line, fits};
use keel_domain::money::Currency;
use std::collections::{BTreeSet, HashMap};

pub trait BudgetReads {
    /// The limits in force in a month, by category.
    fn limits(&self, currency: Currency, month: Date) -> AppResult<HashMap<String, i64>>;
    /// The months after one in which some limit changes.
    fn later_changes(&self, currency: Currency, after: Date) -> AppResult<Vec<Date>>;
}

/// The categories, with their limit and what was spent in them.
pub fn lines(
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
    for currency in [Currency::Cop, Currency::Usd, Currency::Eur] {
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
