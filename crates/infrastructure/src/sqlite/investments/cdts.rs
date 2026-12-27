use super::Sqlite;
use crate::sqlite::stored_date;
use jiff::civil::Date;
use keel_application::{error::AppResult, investments::cdts::*};
use rusqlite::params;

impl CdtReads for Sqlite<'_> {
    fn cdts(&self, account: Option<&str>, id: Option<&str>) -> AppResult<Vec<Stored>> {
        let rows: Vec<Stored> = self.many(
            "SELECT d.id, d.account_id, d.name, d.terms, d.version, d.transaction_id, d.renewed_from,
                    d.closed_on, d.closed_amount, d.closed_transaction_id,
                    (SELECT id FROM cdts WHERE renewed_from = d.id)
             FROM cdts d WHERE (?1 IS NULL OR d.account_id = ?1) AND (?2 IS NULL OR d.id = ?2)
             ORDER BY d.closed_on IS NOT NULL, json_extract(d.terms, '$.maturity'), d.id",
        params![account, id], |f| {
            Ok(Stored {
                id: f.get(0)?,
                account_id: f.get(1)?,
                name: f.get(2)?,
                terms: f.get(3)?,
                version: f.get(4)?,
                transaction_id: f.get(5)?,
                renewed_from: f.get(6)?,
                closed_on: f.get(7)?,
                closed_amount: f.get(8)?,
                closed_transaction_id: f.get(9)?,
                renewed_into: f.get(10)?,
            })
        })?;
        Ok(rows)
    }

    fn received(&self, id: &str) -> AppResult<Vec<ReceivedInterest>> {
        let rows: Vec<(String, String, i64, Option<String>)> = self.many(
            "SELECT date, received_on, amount, transaction_id FROM cdt_payments
         WHERE cdt_id = ?1 ORDER BY date DESC",
            [id],
            |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?)),
        )?;
        rows.into_iter()
            .map(|(date, on, amount, transaction_id)| {
                Ok(ReceivedInterest {
                    date: stored_date(&date)?,
                    received_on: stored_date(&on)?,
                    amount,
                    transaction_id,
                })
            })
            .collect()
    }

    fn has_cdt(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM cdts WHERE id = ?1", [id])
    }

    fn cdt_source(&self, transaction: Option<&str>) -> AppResult<Option<(String, bool)>> {
        self.one(                "SELECT p.account_id, EXISTS (SELECT 1 FROM entries g WHERE g.transaction_id = m.id AND g.role = 'gmf')
                 FROM transactions m JOIN entries p ON p.transaction_id = m.id AND p.role = 'main' AND p.amount < 0
                 WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = 'transfer'",
                [transaction],
                |f| Ok((f.get(0)?, f.get(1)?)),
            )
    }
}

impl CdtWrites for Sqlite<'_> {
    fn insert_cdt(
        &self,
        id: &str,
        account: &str,
        name: &str,
        terms: &str,
        transaction: Option<String>,
        now: i64,
    ) -> AppResult<()> {
        self.run(
            "INSERT INTO cdts (id, account_id, name, terms, transaction_id, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
            params![id, account, name, terms, transaction, now],
        )?;

        Ok(())
    }

    fn set_cdt_funding(&self, id: &str, new: &str) -> AppResult<()> {
        self.run("UPDATE cdts SET transaction_id = ?2 WHERE id = ?1", [id, new])?;

        Ok(())
    }

    fn edit_cdt(&self, id: &str, name: &str, terms: &str) -> AppResult<()> {
        self.run(
            "UPDATE cdts SET name = ?2, terms = ?3, version = version + 1 WHERE id = ?1",
            params![id, name, terms],
        )?;

        Ok(())
    }

    fn remove_cdt(&self, id: &str) -> AppResult<()> {
        self.run("DELETE FROM cdts WHERE id = ?1", [id])?;

        Ok(())
    }

    fn reopen_cdt(&self, id: &str) -> AppResult<()> {
        self.run(
            "UPDATE cdts SET closed_on = NULL, closed_amount = NULL, closed_transaction_id = NULL,
                version = version + 1 WHERE id = ?1",
            [id],
        )?;

        Ok(())
    }

    fn receive_interest(
        &self,
        id: &str,
        date: Date,
        d: &CdtReceipt,
        transaction: Option<String>,
    ) -> AppResult<()> {
        self.run(
            "INSERT INTO cdt_payments VALUES (?1, ?2, ?3, ?4, ?5)",
            params![id, date.to_string(), d.date.to_string(), d.amount, transaction],
        )?;
        self.run("UPDATE cdts SET version = version + 1 WHERE id = ?1", [id])?;

        Ok(())
    }

    fn remove_interest(&self, id: &str, date: Date) -> AppResult<()> {
        self.run(
            "DELETE FROM cdt_payments WHERE cdt_id = ?1 AND date = ?2",
            [id, &date.to_string()],
        )?;
        self.run("UPDATE cdts SET version = version + 1 WHERE id = ?1", [id])?;

        Ok(())
    }

    fn end_cdt(
        &self,
        id: &str,
        date: Date,
        amount: i64,
        transaction: Option<String>,
    ) -> AppResult<()> {
        self.run(
            "UPDATE cdts SET closed_on = ?2, closed_amount = ?3, closed_transaction_id = ?4,
                version = version + 1 WHERE id = ?1",
            params![id, date.to_string(), amount, transaction],
        )?;

        Ok(())
    }

    fn renew_cdt(
        &self,
        new: &str,
        account: &str,
        name: &str,
        terms: &str,
        id: &str,
        now: i64,
    ) -> AppResult<()> {
        self.run(
            "INSERT INTO cdts (id, account_id, name, terms, renewed_from, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
            params![new, account, name, terms, id, now],
        )?;

        Ok(())
    }
}
