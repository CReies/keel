use super::Sqlite;
use jiff::civil::Date;
use keel_application::error::AppResult;
use keel_application::trends::{Flows, Moved, TrendReads};
use rusqlite::params;
use std::collections::HashMap;

impl TrendReads for Sqlite<'_> {
    fn holders(&self) -> AppResult<HashMap<String, String>> {
        Ok(self
            .many("SELECT id, currency FROM accounts", [], |f| Ok((f.get(0)?, f.get(1)?)))?
            .into_iter()
            .collect())
    }
    /// Income and expenses by currency and month, with the same rules as the summary.
    fn flows(&self, from: Date, to: Date) -> AppResult<Flows> {
        Ok(self.many(
        "SELECT a.currency, substr(m.date, 1, 7),
                coalesce(sum(p.amount) FILTER (WHERE m.kind = 'income'), 0),
                coalesce(-sum(p.amount) FILTER (WHERE m.kind <> 'income'), 0)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND (m.kind IN ('income','expense') OR p.role = 'gmf')
           AND m.date BETWEEN ?1 AND ?2
         GROUP BY 1, 2",
    params![from.to_string(), to.to_string()], |f| {
        Ok(((f.get(0)?, f.get(1)?), (f.get(2)?, f.get(3)?)))
    })?.into_iter().collect())
    }

    /// How much the balances moved each month since the beginning, in order.
    fn balances(&self, to: Date) -> AppResult<Vec<Moved>> {
        self.many(
        "SELECT a.currency, substr(coalesce(p.date, m.date), 1, 7), sum(p.amount)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id JOIN accounts a ON a.id = p.account_id
         WHERE m.deleted_at IS NULL AND coalesce(p.date, m.date) <= ?1
         GROUP BY 1, 2 ORDER BY 1, 2",
    [to.to_string()], |f| {
        Ok(Moved { currency: f.get(0)?, month: f.get(1)?, amount: f.get(2)? })
    })
    }
}
