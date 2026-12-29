//! What came in and what was spent in a period, next to another one.

use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use crate::region::RegionReads;
use jiff::{ToSpan, civil::Date};
use keel_domain::money::{Currency, divide_rounding};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Deserialize)]
pub struct PeriodQuery {
    /// Any day of the requested month. Without a value, the current month.
    month: Option<Date>,
    /// Any other period, with both ends. They win over the month.
    from: Option<Date>,
    to: Option<Date>,
    #[serde(default)]
    compare: CompareWith,
}

#[derive(Debug, Default, Clone, Copy, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "dashboard/")]
pub enum CompareWith {
    /// The one right before, just as long.
    #[default]
    Previous,
    /// The same dates a year before.
    Year,
}

#[derive(Debug, PartialEq, Serialize, TS)]
#[ts(export, export_to = "dashboard/")]
pub struct DateRange {
    #[ts(type = "string")]
    pub from: Date,
    #[ts(type = "string")]
    pub to: Date,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "dashboard/")]
pub struct Summary {
    #[ts(type = "string")]
    pub today: Date,
    pub period: DateRange,
    pub previous: DateRange,
    pub currencies: Vec<CurrencySummary>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "dashboard/")]
pub struct CurrencySummary {
    pub currency: Currency,
    pub income: i64,
    pub expenses: i64,
    pub previous_income: i64,
    pub previous_expenses: i64,
    /// Also those with expenses only in the previous period: their parent compares with them.
    pub categories: Vec<CategoryExpense>,
    /// Only the days with expenses, in order.
    pub days: Vec<DayExpense>,
    pub previous_days: Vec<DayExpense>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "dashboard/")]
pub struct CategoryExpense {
    pub category_id: Option<String>,
    pub total: i64,
    pub previous: i64,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "dashboard/")]
pub struct DayExpense {
    pub date: String,
    pub total: i64,
}

/// The requested month and the previous one up to the same day, to compare equal periods.
pub fn periods(month: Date, today: Date) -> Result<(DateRange, DateRange), jiff::Error> {
    compare(month.first_of_month(), month.last_of_month(), today, CompareWith::Previous)
}

/// A period and the one it is compared with. One in progress ends today, and so does its pair.
pub fn compare(
    from: Date,
    to: Date,
    today: Date,
    with: CompareWith,
) -> Result<(DateRange, DateRange), jiff::Error> {
    let in_progress = from <= today && today < to;
    let whole_months = from.day() == 1 && to == to.last_of_month();
    let end = if in_progress { today } else { to };
    let months = match with {
        CompareWith::Year => Some(12),
        CompareWith::Previous if whole_months => {
            Some(from.until((jiff::Unit::Month, to))?.get_months() + 1)
        }
        CompareWith::Previous => None,
    };
    let previous = if let Some(n) = months {
        // checked_sub clamps to the last day: March 30 is compared with February 28.
        let same_day = end.checked_sub(n.months())?;
        let month_end = !in_progress && end == end.last_of_month();
        DateRange {
            from: from.checked_sub(n.months())?,
            to: if month_end { same_day.last_of_month() } else { same_day },
        }
    } else {
        let days = from.until(to)?.get_days() + 1;
        DateRange { from: from.checked_sub(days.days())?, to: end.checked_sub(days.days())? }
    };
    Ok((DateRange { from, to: end }, previous))
}

/// What is spent in a month in a category, on average.
#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "dashboard/")]
pub struct AverageExpense {
    pub currency: Currency,
    pub category_id: Option<String>,
    pub monthly: i64,
}

/// What was spent in a category in some days.
pub struct Spent {
    pub currency: Currency,
    pub category_id: Option<String>,
    pub total: i64,
}

pub trait SummaryReads {
    /// Transfers and adjustments are left out. The tax of a transfer does count as an expense.
    fn by_currency(
        &self,
        period: &DateRange,
        previous: &DateRange,
    ) -> AppResult<Vec<CurrencySummary>>;
    /// The date of the first transaction that is not an opening balance.
    fn first_date(&self) -> AppResult<Option<Date>>;
    fn spent_by_category(&self, from: Date, to: Date) -> AppResult<Vec<Spent>>;
}

/// Complete months that an average looks at, at most.
const AVERAGE_MONTHS: i32 = 6;

pub fn summary(
    s: &(impl SummaryReads + RegionReads + ?Sized),
    q: &PeriodQuery,
    today: Date,
) -> AppResult<Summary> {
    let invalid = || AppError::Invalid(ErrorCode::InvalidDate);
    let month = q.month.unwrap_or(today);
    let (from, to) = match (q.from, q.to) {
        (Some(from), Some(to)) => (from, to),
        _ => (month.first_of_month(), month.last_of_month()),
    };
    check_date(from)?;
    check_date(to)?;
    if from > to {
        return Err(invalid());
    }
    let (period, previous) = compare(from, to, today, q.compare).map_err(|_| invalid())?;
    let mut currencies = s.by_currency(&period, &previous)?;
    let main = s.region()?.currency;
    currencies.sort_by_key(|c| c.currency != main);
    Ok(Summary { today, period, previous, currencies })
}

/// Of the last complete months, from the first one with transactions.
pub fn averages(s: &(impl SummaryReads + ?Sized), today: Date) -> AppResult<Vec<AverageExpense>> {
    let this_month = today.first_of_month();
    let Some(first) = s.first_date()? else { return Ok(vec![]) };
    // A month that began halfway would lower the average.
    let whole =
        if first.day() == 1 { first } else { first.first_of_month().saturating_add(1.month()) };
    let from = whole.max(this_month.saturating_sub(AVERAGE_MONTHS.months()));
    let months = from.until((jiff::Unit::Month, this_month)).map_or(0, |s| s.get_months());
    if months <= 0 {
        return Ok(vec![]);
    }
    let average = |x: Spent| AverageExpense {
        currency: x.currency,
        category_id: x.category_id,
        monthly: i64::try_from(divide_rounding(x.total.into(), months.into())).unwrap_or(x.total),
    };
    let spent = s.spent_by_category(from, this_month.saturating_sub(1.day()))?;
    Ok(spent.into_iter().map(average).collect())
}

/// In all the categories together. Empty if nothing is known.
pub fn total_average(list: &[AverageExpense], currency: Currency) -> Option<i64> {
    let own = list.iter().filter(|a| a.currency == currency).map(|a| a.monthly);
    Some(own.fold(0, i64::saturating_add)).filter(|total| *total > 0)
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    #[test]
    fn compares_up_to_the_same_day() {
        let (p, a) = periods(date(2027, 3, 11), date(2027, 3, 11)).unwrap();
        assert_eq!(p, DateRange { from: date(2027, 3, 1), to: date(2027, 3, 11) });
        assert_eq!(a, DateRange { from: date(2027, 2, 1), to: date(2027, 2, 11) });
    }

    #[test]
    fn clamps_on_short_months_and_leap_years() {
        let (_, a) = periods(date(2027, 3, 31), date(2027, 3, 31)).unwrap();
        assert_eq!(a.to, date(2027, 2, 28));
        let (_, a) = periods(date(2028, 3, 30), date(2028, 3, 30)).unwrap();
        assert_eq!(a.to, date(2028, 2, 29));
    }

    #[test]
    fn whole_months_are_compared_with_as_many_before() {
        let (_, a) =
            compare(date(2027, 1, 1), date(2027, 3, 31), date(2027, 6, 1), CompareWith::Previous)
                .unwrap();
        assert_eq!(a, DateRange { from: date(2026, 10, 1), to: date(2026, 12, 31) });
        // A year in progress, up to the same day.
        let (p, a) =
            compare(date(2027, 1, 1), date(2027, 12, 31), date(2027, 3, 11), CompareWith::Previous)
                .unwrap();
        assert_eq!(p.to, date(2027, 3, 11));
        assert_eq!(a, DateRange { from: date(2026, 1, 1), to: date(2026, 3, 11) });
    }

    #[test]
    fn any_range_is_compared_with_the_days_before() {
        let today = date(2027, 6, 1);
        let (_, a) =
            compare(date(2027, 3, 10), date(2027, 3, 16), today, CompareWith::Previous).unwrap();
        assert_eq!(a, DateRange { from: date(2027, 3, 3), to: date(2027, 3, 9) });
        let (_, a) =
            compare(date(2027, 5, 30), date(2027, 6, 5), today, CompareWith::Previous).unwrap();
        assert_eq!(a, DateRange { from: date(2027, 5, 23), to: date(2027, 5, 25) });
    }

    #[test]
    fn a_year_before_keeps_the_dates() {
        let today = date(2028, 6, 1);
        let year = |from, to| compare(from, to, today, CompareWith::Year).unwrap().1;
        assert_eq!(
            year(date(2028, 2, 1), date(2028, 2, 29)),
            DateRange { from: date(2027, 2, 1), to: date(2027, 2, 28) }
        );
        assert_eq!(year(date(2027, 2, 1), date(2027, 2, 28)).to, date(2026, 2, 28));
        assert_eq!(year(date(2029, 2, 1), date(2029, 2, 28)).to, date(2028, 2, 29));
        assert_eq!(
            year(date(2028, 3, 10), date(2028, 3, 16)),
            DateRange { from: date(2027, 3, 10), to: date(2027, 3, 16) }
        );
    }

    #[test]
    fn a_past_month_is_compared_in_full() {
        let (p, a) = periods(date(2027, 1, 5), date(2027, 3, 11)).unwrap();
        assert_eq!(p.to, date(2027, 1, 31));
        assert_eq!(a, DateRange { from: date(2026, 12, 1), to: date(2026, 12, 31) });
    }
}
