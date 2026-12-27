use super::{Sqlite, internal};
use jiff::civil::Date;
use keel_application::error::{AppError, AppResult};
use keel_application::reconciliation::{
    Changed, Closing, ReconciliationReads, ReconciliationWrites,
};
use keel_domain::reconciliation::Record;
use rusqlite::params;

impl ReconciliationReads for Sqlite<'_> {
    fn balance_at(&self, account_id: &str, date: Date) -> AppResult<i64> {
        self.one(
            "SELECT coalesce(sum(p.amount), 0) FROM entries p
         JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
         WHERE p.account_id = ?1 AND coalesce(p.date, m.date) <= ?2",
            params![account_id, date.to_string()],
            |f| f.get(0),
        )?
        .ok_or_else(|| AppError::Internal("missing balance".into()))
    }
    fn records(&self, account_id: &str, from: Date) -> AppResult<Vec<Record>> {
        self.many(
            "SELECT m.id, max(coalesce(p.date, m.date)) AS day, sum(p.amount) AS total,
                v.amount IS sum(p.amount) AS confirmed, max(p.role = 'gmf'), m.search_text
         FROM entries p
         JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
         LEFT JOIN verified v ON v.transaction_id = m.id AND v.account_id = p.account_id
         WHERE p.account_id = ?1 AND m.kind <> 'opening'
         GROUP BY m.id HAVING day >= ?2 OR NOT confirmed ORDER BY day, m.id",
            params![account_id, from.to_string()],
            |f| {
                let day: String = f.get(1)?;
                Ok(Record {
                    id: f.get(0)?,
                    date: day.parse().map_err(|_| rusqlite::Error::InvalidQuery)?,
                    amount: f.get(2)?,
                    verified: f.get(3)?,
                    has_gmf: f.get(4)?,
                    text: f.get(5)?,
                })
            },
        )
    }
    fn closings(&self, account_id: &str) -> AppResult<Vec<Closing>> {
        let rows: Vec<(String, i64, i64)> = self.many(
            "SELECT date, balance, created_at FROM closings WHERE account_id = ?1
         ORDER BY date DESC LIMIT 12",
            [account_id],
            |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?)),
        )?;
        let mut touched = self
            .0
            .prepare_cached(
                "SELECT DISTINCT m.id, m.date, m.description, m.deleted_at IS NOT NULL
         FROM transactions m JOIN entries p ON p.transaction_id = m.id
         WHERE p.account_id = ?1 AND m.updated_at > ?2
           AND (coalesce(p.date, m.date) <= ?3 OR m.created_at <= ?2)
         ORDER BY m.updated_at DESC LIMIT 10",
            )
            .map_err(internal)?;
        rows.into_iter()
            .map(|(date, balance, created)| {
                let day: Date = date.parse().map_err(|_| AppError::Internal("date".into()))?;
                let change = self.balance_at(account_id, day)? - balance;
                let changed = if change == 0 {
                    vec![]
                } else {
                    touched
                        .query_map(params![account_id, created, date], |f| {
                            Ok(Changed {
                                id: f.get(0)?,
                                date: f.get(1)?,
                                description: f.get(2)?,
                                deleted: f.get(3)?,
                            })
                        })
                        .map_err(internal)?
                        .collect::<Result<_, _>>()
                        .map_err(internal)?
                };
                Ok(Closing { date, balance, change, changed })
            })
            .collect()
    }
}

impl ReconciliationWrites for Sqlite<'_> {
    fn confirm_through(
        &self,
        account_id: &str,
        date: Date,
        balance: i64,
        now: i64,
    ) -> AppResult<()> {
        let day = date.to_string();
        self.run(
            "INSERT INTO closings (account_id, date, balance, created_at) VALUES (?1, ?2, ?3, ?4)
         ON CONFLICT DO UPDATE SET balance = excluded.balance, created_at = excluded.created_at",
            params![account_id, day, balance, now],
        )?;
        self.run(
            "INSERT INTO verified (transaction_id, account_id, amount)
         SELECT m.id, p.account_id, sum(p.amount) FROM entries p
         JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
         WHERE p.account_id = ?1 AND coalesce(p.date, m.date) <= ?2 GROUP BY m.id
         ON CONFLICT DO UPDATE SET amount = excluded.amount",
            params![account_id, day],
        )?;

        Ok(())
    }
    fn reopen(&self, account_id: &str, date: &str) -> AppResult<()> {
        self.run("DELETE FROM closings WHERE account_id = ?1 AND date = ?2", [account_id, date])?;
        Ok(())
    }
}
