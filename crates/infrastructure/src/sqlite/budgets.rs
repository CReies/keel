use super::Sqlite;
use super::{known_currency, stored_date};
use jiff::civil::Date;
use keel_application::budgets::{BudgetReads, BudgetWrites};
use keel_application::error::AppResult;
use keel_domain::money::Currency;
use rusqlite::params;
use std::collections::HashMap;

impl BudgetReads for Sqlite<'_> {
    fn budget_currencies(&self) -> AppResult<Vec<Currency>> {
        let codes: Vec<String> =
            self.many("SELECT DISTINCT currency FROM budgets", [], |f| f.get(0))?;
        codes.iter().map(|k| known_currency(k)).collect()
    }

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

impl BudgetWrites for Sqlite<'_> {
    fn set_limit(
        &self,
        category: &str,
        currency: Currency,
        month: Date,
        amount: Option<i64>,
    ) -> AppResult<()> {
        let sql = "INSERT INTO budgets VALUES (?1, ?2, ?3, ?4)
                   ON CONFLICT DO UPDATE SET amount = excluded.amount";
        self.run(sql, params![category, currency.code(), month.to_string(), amount])?;
        Ok(())
    }
}
