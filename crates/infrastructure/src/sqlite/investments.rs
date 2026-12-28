mod assets;
mod cdts;
mod imported;
use super::Sqlite;
use jiff::{ToSpan, civil::Date};
use keel_application::{
    error::AppResult,
    investments::{InvestmentReads, InvestmentWrites},
};
use rusqlite::params;

impl InvestmentReads for Sqlite<'_> {
    fn recorded_transfer(
        &self,
        bank: &str,
        seen: i64,
        investment: &str,
        date: Date,
    ) -> AppResult<Option<String>> {
        let near = |days: i64| date.saturating_add(days.days()).to_string();
        Ok(self.one(
            "SELECT min(m.date) FROM transactions m JOIN entries p ON p.transaction_id = m.id
             WHERE m.deleted_at IS NULL AND p.account_id = ?1 AND p.role = 'main' AND p.amount = ?2
               AND coalesce(p.date, m.date) BETWEEN ?3 AND ?4
               AND (m.kind IN ('income','expense') OR (m.kind = 'transfer' AND EXISTS (
                     SELECT 1 FROM entries o WHERE o.transaction_id = m.id AND o.account_id = ?5)))
               AND NOT EXISTS (SELECT 1 FROM cdts WHERE m.id IN (transaction_id, closed_transaction_id))
               AND NOT EXISTS (SELECT 1 FROM cdt_payments WHERE transaction_id = m.id)",
            params![bank, seen, near(-5), near(5), investment],
            |f| f.get(0),
        )?.flatten())
    }
}

impl InvestmentWrites for Sqlite<'_> {
    fn take_back_transfer(&self, id: Option<&str>, now: i64) -> AppResult<()> {
        self.run(
            "UPDATE transactions SET deleted_at = ?2, updated_at = ?2, version = version + 1
         WHERE id = ?1 AND deleted_at IS NULL",
            params![id, now],
        )?;
        Ok(())
    }
}
