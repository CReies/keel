mod writes;
use super::Sqlite;
use crate::prices::stored_date;
use jiff::civil::Date;
use keel_application::error::{AppError, AppResult};
use keel_application::loans::{Existing, LoanReads, Posting, Terms};
use keel_domain::{loans::LoanDirection, money::rate::Rate, transactions::TransactionKind};
use rusqlite::params;

impl LoanReads for Sqlite<'_> {
    fn loan_terms(&self, id: &str) -> AppResult<Option<Terms>> {
        let row = self.one(
            "SELECT direction, annual, due, installment FROM loans WHERE account_id = ?1",
            [id],
            |f| {
                let text = |i| f.get::<_, Option<String>>(i);
                Ok((f.get::<_, String>(0)?, text(1)?, text(2)?, f.get(3)?))
            },
        )?;
        let Some((direction, annual, due, installment)) = row else { return Ok(None) };
        Ok(Some(Terms {
            direction: LoanDirection::from_code(&direction).ok_or(AppError::Internal(direction))?,
            annual: annual.as_deref().and_then(Rate::parse),
            due: due.as_deref().map(stored_date).transpose()?,
            installment,
        }))
    }

    fn loan_direction(&self, account: &str) -> AppResult<Option<LoanDirection>> {
        let code: Option<String> =
            self.one("SELECT direction FROM loans WHERE account_id = ?1", [account], |f| f.get(0))?;
        Ok(code.as_deref().and_then(LoanDirection::from_code))
    }

    fn loan_postings(&self, id: &str) -> AppResult<Vec<Posting>> {
        let sql=
        "SELECT m.id, m.date, m.kind, sum(p.amount),
                (SELECT o.account_id FROM entries o
                 WHERE o.transaction_id = m.id AND o.account_id <> ?1 LIMIT 1),
                (SELECT abs(sum(x.amount)) FROM transactions i JOIN entries x ON x.transaction_id = i.id
                 WHERE i.id = v.interest_id AND i.deleted_at IS NULL),
                EXISTS (SELECT 1 FROM loan_movements y WHERE y.interest_id = m.id)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id AND p.account_id = ?1
         LEFT JOIN loan_movements v ON v.transaction_id = m.id
         WHERE m.deleted_at IS NULL GROUP BY m.id ORDER BY m.date DESC, m.created_at DESC, m.id DESC";
        let rows = self.many(sql, [id], |f| {
            let kind: String = f.get(2)?;
            Ok((
                f.get::<_, String>(1)?,
                Posting {
                    id: f.get(0)?,
                    date: Date::ZERO,
                    kind: TransactionKind::from_code(&kind),
                    amount: f.get(3)?,
                    account: f.get(4)?,
                    interest: f.get::<_, Option<i64>>(5)?.unwrap_or(0),
                    included: f.get(6)?,
                },
            ))
        })?;
        rows.into_iter().map(|(date, p)| Ok(Posting { date: stored_date(&date)?, ..p })).collect()
    }

    fn loan_scheduled(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM schedules WHERE ?1 IN (account_id, to_account_id)", [id])
    }

    fn existing_movement(&self, id: &str, comes_in: bool) -> AppResult<Option<Existing>> {
        let row = self.one(
            "SELECT p.id, p.account_id, a.currency, m.kind, p.category_id, p.amount, m.date
             FROM transactions m
             JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
             JOIN accounts a ON a.id = p.account_id
             WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = ?2 AND a.role <> 'card'
               AND (p.amount > 0) = ?3
               AND NOT EXISTS (SELECT 1 FROM loans WHERE account_id = p.account_id)
               AND (SELECT count(*) FROM entries x
                    WHERE x.transaction_id = m.id AND x.role = 'main') = 1",
            params![id, if comes_in { "income" } else { "expense" }, comes_in],
            |f| {
                let x = Existing {
                    entry: f.get(0)?,
                    account: f.get(1)?,
                    currency: f.get(2)?,
                    was: f.get(3)?,
                    category: f.get(4)?,
                    amount: f.get::<_, i64>(5)?.abs(),
                    date: Date::ZERO,
                };
                Ok((x, f.get::<_, String>(6)?))
            },
        )?;
        row.map(|(x, date)| Ok(Existing { date: stored_date(&date)?, ..x })).transpose()
    }

    fn similar_movement(
        &self,
        account: &str,
        amount: i64,
        from: Date,
        to: Date,
    ) -> AppResult<Option<String>> {
        Ok(self
            .one(
                "SELECT min(m.date) FROM transactions m JOIN entries p ON p.transaction_id = m.id
         WHERE m.deleted_at IS NULL AND m.kind IN ('income','expense') AND p.account_id = ?1
           AND p.role = 'main' AND p.amount = ?2 AND coalesce(p.date, m.date) BETWEEN ?3 AND ?4",
                params![account, amount, from.to_string(), to.to_string()],
                |f| f.get(0),
            )?
            .flatten())
    }

    fn has_payment(&self, tx: &str, id: &str) -> AppResult<bool> {
        self.exists(
            "SELECT 1 FROM loan_movements WHERE transaction_id = ?1 AND loan_id = ?2",
            [tx, id],
        )
    }

    fn linked_movements(&self, id: &str) -> AppResult<Vec<String>> {
        self.many(
            "SELECT transaction_id FROM loan_movements WHERE loan_id = ?1 AND was IS NOT NULL",
            [id],
            |f| f.get(0),
        )
    }
}
