use super::{Sqlite, known_currency};
use jiff::civil::Date;
use keel_application::error::AppResult;
use keel_application::summary::{
    CategoryExpense, CurrencySummary, DateRange, DayExpense, Spent, SummaryReads,
};
use rusqlite::params;

impl SummaryReads for Sqlite<'_> {
    fn by_currency(&self, p: &DateRange, a: &DateRange) -> AppResult<Vec<CurrencySummary>> {
        // The pair may start a year before: what is in between belongs to neither.
        let sql = "SELECT a.currency,
                coalesce(sum(p.amount) FILTER (WHERE m.kind = 'income' AND m.date >= ?1), 0),
                coalesce(-sum(p.amount) FILTER (WHERE m.kind <> 'income' AND m.date >= ?1), 0),
                coalesce(sum(p.amount) FILTER (WHERE m.kind = 'income' AND m.date <= ?4), 0),
                coalesce(-sum(p.amount) FILTER (WHERE m.kind <> 'income' AND m.date <= ?4), 0)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND (m.kind IN ('income','expense') OR p.role = 'gmf')
           AND (m.date BETWEEN ?1 AND ?2 OR m.date BETWEEN ?3 AND ?4)
         GROUP BY 1 ORDER BY a.currency <> 'COP', a.currency";
        let [from, to, before, until] = [p.from, p.to, a.from, a.to].map(|d| d.to_string());
        let rows: Vec<(String, i64, i64, i64, i64)> =
            self.many(sql, [&from, &to, &before, &until], |f| {
                Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?, f.get(4)?))
            })?;
        let sql = "SELECT p.category_id,
                coalesce(-sum(p.amount) FILTER (WHERE m.date >= ?1), 0),
                coalesce(-sum(p.amount) FILTER (WHERE m.date <= ?4), 0)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND (m.kind = 'expense' OR p.role = 'gmf')
           AND (m.date BETWEEN ?1 AND ?2 OR m.date BETWEEN ?3 AND ?4) AND a.currency = ?5
         GROUP BY 1 ORDER BY 2 DESC";
        rows.into_iter()
            .map(|(code, income, expenses, previous_income, previous_expenses)| {
                let categories = self.many(sql, [&from, &to, &before, &until, &code], |f| {
                    Ok(CategoryExpense {
                        category_id: f.get(0)?,
                        total: f.get(1)?,
                        previous: f.get(2)?,
                    })
                })?;
                Ok(CurrencySummary {
                    currency: known_currency(&code)?,
                    income,
                    expenses,
                    previous_income,
                    previous_expenses,
                    categories,
                    days: self.spent_by_day(p, &code)?,
                    previous_days: self.spent_by_day(a, &code)?,
                })
            })
            .collect()
    }

    fn first_date(&self) -> AppResult<Option<Date>> {
        let sql =
            "SELECT min(date) FROM transactions WHERE deleted_at IS NULL AND kind <> 'opening'";
        let first: Option<Option<String>> = self.one(sql, [], |f| f.get(0))?;
        Ok(first.flatten().and_then(|d| d.parse().ok()))
    }

    fn spent_by_category(&self, from: Date, to: Date) -> AppResult<Vec<Spent>> {
        let sql = "SELECT a.currency, p.category_id, -sum(p.amount)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND (m.kind = 'expense' OR p.role = 'gmf')
           AND m.date BETWEEN ?1 AND ?2
         GROUP BY 1, 2";
        let rows: Vec<(String, Option<String>, i64)> =
            self.many(sql, [from.to_string(), to.to_string()], |f| {
                Ok((f.get(0)?, f.get(1)?, f.get(2)?))
            })?;
        rows.into_iter()
            .map(|(code, category_id, total)| {
                Ok(Spent { currency: known_currency(&code)?, category_id, total })
            })
            .collect()
    }
}

impl Sqlite<'_> {
    fn spent_by_day(&self, r: &DateRange, currency: &str) -> AppResult<Vec<DayExpense>> {
        let sql = "SELECT m.date, -sum(p.amount)
             FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
             WHERE m.deleted_at IS NULL AND (m.kind = 'expense' OR p.role = 'gmf')
               AND m.date BETWEEN ?1 AND ?2 AND a.currency = ?3
             GROUP BY 1 ORDER BY 1";
        self.many(sql, params![r.from.to_string(), r.to.to_string(), currency], |f| {
            Ok(DayExpense { date: f.get(0)?, total: f.get(1)? })
        })
    }
}
