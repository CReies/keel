use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::{AppState, transactions};
use axum::{
    Json,
    extract::{Query, State},
};
use jiff::{ToSpan, civil::Date};
use keel_core::money::{Currency, divide_rounding};
use rusqlite::{Connection, params};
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
#[ts(export)]
pub enum CompareWith {
    /// The one right before, just as long.
    #[default]
    Previous,
    /// The same dates a year before.
    Year,
}

#[derive(Debug, PartialEq, Serialize, TS)]
#[ts(export)]
pub struct DateRange {
    #[ts(type = "string")]
    pub from: Date,
    #[ts(type = "string")]
    pub to: Date,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Summary {
    #[ts(type = "string")]
    pub today: Date,
    pub period: DateRange,
    pub previous: DateRange,
    pub currencies: Vec<CurrencySummary>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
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
#[ts(export)]
pub struct CategoryExpense {
    pub category_id: Option<String>,
    pub total: i64,
    pub previous: i64,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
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

pub async fn show(
    State(e): State<AppState>,
    Query(q): Query<PeriodQuery>,
) -> ApiResult<Json<Summary>> {
    let today = e.clock.today();
    let invalid = || ApiError::Invalid(ErrorCode::InvalidDate);
    let month = q.month.unwrap_or(today);
    let (from, to) = match (q.from, q.to) {
        (Some(from), Some(to)) => (from, to),
        _ => (month.first_of_month(), month.last_of_month()),
    };
    transactions::check_date(from)?;
    transactions::check_date(to)?;
    if from > to {
        return Err(invalid());
    }
    let (period, previous) = compare(from, to, today, q.compare).map_err(|_| invalid())?;
    e.db.read(move |c| {
        let currencies = by_currency(c, &period, &previous)?;
        Ok(Json(Summary { today, period, previous, currencies }))
    })
    .await
}

pub fn by_currency(
    c: &Connection,
    p: &DateRange,
    a: &DateRange,
) -> ApiResult<Vec<CurrencySummary>> {
    // Transfers and adjustments are left out. The 4x1000 of a transfer does count as an expense.
    // The pair may start a year before: what is in between belongs to neither.
    let mut totals = c.prepare_cached(
        "SELECT a.currency,
                coalesce(sum(p.amount) FILTER (WHERE m.kind = 'income' AND m.date >= ?1), 0),
                coalesce(-sum(p.amount) FILTER (WHERE m.kind <> 'income' AND m.date >= ?1), 0),
                coalesce(sum(p.amount) FILTER (WHERE m.kind = 'income' AND m.date <= ?4), 0),
                coalesce(-sum(p.amount) FILTER (WHERE m.kind <> 'income' AND m.date <= ?4), 0)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND (m.kind IN ('income','expense') OR p.role = 'gmf')
           AND (m.date BETWEEN ?1 AND ?2 OR m.date BETWEEN ?3 AND ?4)
         GROUP BY 1 ORDER BY a.currency <> 'COP', a.currency",
    )?;
    let range = params![p.from.to_string(), p.to.to_string(), a.from.to_string(), a.to.to_string()];
    let rows: Vec<(String, i64, i64, i64, i64)> = totals
        .query_map(range, |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?, f.get(4)?)))?
        .collect::<Result<_, _>>()?;
    let mut detail = c.prepare_cached(
        "SELECT p.category_id,
                coalesce(-sum(p.amount) FILTER (WHERE m.date >= ?1), 0),
                coalesce(-sum(p.amount) FILTER (WHERE m.date <= ?4), 0)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND (m.kind = 'expense' OR p.role = 'gmf')
           AND (m.date BETWEEN ?1 AND ?2 OR m.date BETWEEN ?3 AND ?4) AND a.currency = ?5
         GROUP BY 1 ORDER BY 2 DESC",
    )?;
    rows.into_iter()
        .map(|(code, income, expenses, previous_income, previous_expenses)| {
            let range = params![
                p.from.to_string(),
                p.to.to_string(),
                a.from.to_string(),
                a.to.to_string(),
                code
            ];
            let categories = detail
                .query_map(range, |f| {
                    Ok(CategoryExpense {
                        category_id: f.get(0)?,
                        total: f.get(1)?,
                        previous: f.get(2)?,
                    })
                })?
                .collect::<Result<_, _>>()?;
            Ok(CurrencySummary {
                currency: known_currency(&code)?,
                income,
                expenses,
                previous_income,
                previous_expenses,
                categories,
                days: by_day(c, p, &code)?,
                previous_days: by_day(c, a, &code)?,
            })
        })
        .collect()
}

fn known_currency(code: &str) -> ApiResult<Currency> {
    Currency::from_code(code).ok_or_else(|| ApiError::Internal(format!("unknown currency: {code}")))
}

fn by_day(c: &Connection, r: &DateRange, currency: &str) -> ApiResult<Vec<DayExpense>> {
    let days = c
        .prepare_cached(
            "SELECT m.date, -sum(p.amount)
             FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
             WHERE m.deleted_at IS NULL AND (m.kind = 'expense' OR p.role = 'gmf')
               AND m.date BETWEEN ?1 AND ?2 AND a.currency = ?3
             GROUP BY 1 ORDER BY 1",
        )?
        .query_map(params![r.from.to_string(), r.to.to_string(), currency], |f| {
            Ok(DayExpense { date: f.get(0)?, total: f.get(1)? })
        })?
        .collect::<Result<_, _>>()?;
    Ok(days)
}

/// What is spent in a month in a category, on average.
#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct AverageExpense {
    pub currency: Currency,
    pub category_id: Option<String>,
    pub monthly: i64,
}

/// Complete months that an average looks at, at most.
const AVERAGE_MONTHS: i32 = 6;

/// Of the last complete months, from the first one with transactions.
pub fn averages(c: &Connection, today: Date) -> ApiResult<Vec<AverageExpense>> {
    let this_month = today.first_of_month();
    let first: Option<String> = c
        .prepare_cached(
            "SELECT min(date) FROM transactions WHERE deleted_at IS NULL AND kind <> 'opening'",
        )?
        .query_row([], |f| f.get(0))?;
    let Some(first) = first.and_then(|d| d.parse::<Date>().ok()) else { return Ok(vec![]) };
    // A month that began halfway would lower the average.
    let whole =
        if first.day() == 1 { first } else { first.first_of_month().saturating_add(1.month()) };
    let from = whole.max(this_month.saturating_sub(AVERAGE_MONTHS.months()));
    let months = from.until((jiff::Unit::Month, this_month)).map_or(0, |s| s.get_months());
    if months <= 0 {
        return Ok(vec![]);
    }
    let to = this_month.saturating_sub(1.day());
    let mut s = c.prepare_cached(
        "SELECT a.currency, p.category_id, -sum(p.amount)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND (m.kind = 'expense' OR p.role = 'gmf')
           AND m.date BETWEEN ?1 AND ?2
         GROUP BY 1, 2",
    )?;
    let mut rows = s.query([from.to_string(), to.to_string()])?;
    let mut list = vec![];
    while let Some(f) = rows.next()? {
        let code: String = f.get(0)?;
        let total: i64 = f.get(2)?;
        let monthly = divide_rounding(total.into(), months.into());
        list.push(AverageExpense {
            currency: known_currency(&code)?,
            category_id: f.get(1)?,
            monthly: i64::try_from(monthly).unwrap_or(total),
        });
    }
    Ok(list)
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
