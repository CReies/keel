use super::Sqlite;
use crate::prices::stored_date;
use jiff::civil::Date;
use keel_application::budgets::BudgetReads;
use keel_application::error::AppResult;
use keel_domain::money::Currency;
use std::collections::HashMap;

impl BudgetReads for Sqlite<'_> {
    fn limits(&self, currency: Currency, month: Date) -> AppResult<HashMap<String, i64>> {
        // With max(), SQLite takes the other columns from the row of the latest month.
        let sql = "SELECT category_id, amount, max(month) FROM budgets
                   WHERE currency = ?1 AND month <= ?2 GROUP BY category_id";
        let rows: Vec<(String, Option<i64>)> =
            self.many(sql, [currency.code(), &month.to_string()], |f| Ok((f.get(0)?, f.get(1)?)))?;
        Ok(rows.into_iter().filter_map(|(id, amount)| Some((id, amount?))).collect())
    }

    fn later_changes(&self, currency: Currency, after: Date) -> AppResult<Vec<Date>> {
        let sql = "SELECT DISTINCT month FROM budgets WHERE currency = ?1 AND month > ?2";
        let months: Vec<String> =
            self.many(sql, [currency.code(), &after.to_string()], |f| f.get(0))?;
        months.iter().map(|m| Ok(stored_date(m)?)).collect()
    }
}
