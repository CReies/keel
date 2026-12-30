use super::Sqlite;
use jiff::civil::Date;
use keel_application::{
    cards::{CardDetail, StatementReads, StatementWrites, statements::StatementInput},
    error::{AppError, AppResult},
};
use keel_domain::statements::{CardLine, CardStatement};
use rusqlite::params;

impl StatementReads for Sqlite<'_> {
    fn statement_imported(&self, id: &str, cutoff: Date) -> AppResult<Option<bool>> {
        self.one(
        "SELECT import_id IS NOT NULL FROM card_statements WHERE account_id = ?1 AND cutoff = ?2",
[id, &cutoff.to_string()], |f| f.get(0))
    }

    fn imported_charge(&self, key: &str) -> AppResult<Option<String>> {
        Ok(crate::sqlite::imported::entity(self.0, "reading", "transaction", key)?)
    }

    fn transaction_exists(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM transactions WHERE id = ?1", [id])
    }

    fn earlier_purchases(
        &self,
        account_id: &str,
        l: &CardLine,
        from: Date,
        to: Date,
    ) -> AppResult<Vec<String>> {
        self.many(
            "SELECT m.id FROM transactions m
         JOIN entries p ON p.transaction_id = m.id AND p.account_id = ?1
         LEFT JOIN card_lines x ON x.transaction_id = m.id AND x.account_id = ?1
         WHERE m.deleted_at IS NULL AND coalesce(p.date, m.date) BETWEEN ?2 AND ?3
         GROUP BY m.id HAVING sum(p.amount) = ?4
         ORDER BY abs(julianday(m.date) - julianday(?5)), count(x.position) = 0, m.id",
            params![
                account_id,
                from.to_string(),
                to.to_string(),
                l.row.amount,
                l.row.date.to_string()
            ],
            |f| f.get(0),
        )
    }

    fn has_card_detail(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM card_details WHERE transaction_id = ?1", [id])
    }
}

impl StatementWrites for Sqlite<'_> {
    fn save_statement(&self, id: &str, cutoff: Date, d: &StatementInput) -> AppResult<()> {
        self.run(
            "INSERT INTO card_statements (account_id, cutoff, due, minimum, total, interest, late_interest)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
             ON CONFLICT DO UPDATE SET due = excluded.due, minimum = excluded.minimum,
               total = excluded.total, interest = excluded.interest,
               late_interest = excluded.late_interest",
            params![
                id,
                cutoff.to_string(),
                d.due.to_string(),
                d.minimum,
                d.total,
                d.interest,
                d.late_interest
            ],
        )?;

        Ok(())
    }

    fn remove_statement(&self, id: &str, cutoff: Date) -> AppResult<()> {
        self.run(
            "DELETE FROM card_statements WHERE account_id = ?1 AND cutoff = ?2",
            [id, &cutoff.to_string()],
        )?;

        Ok(())
    }

    fn import_statement(
        &self,
        account_id: &str,
        s: &CardStatement,
        import_id: &str,
    ) -> AppResult<()> {
        self.run(
            "INSERT OR REPLACE INTO card_statements (account_id, cutoff, from_date, due,
                   minimum, total, alternative, interest, late_interest, import_id)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)",
            params![
                account_id,
                s.to.to_string(),
                s.from.to_string(),
                s.due.to_string(),
                s.minimum,
                s.total,
                s.alternative,
                s.interest,
                s.late_interest,
                import_id
            ],
        )?;

        Ok(())
    }

    fn import_line(
        &self,
        account_id: &str,
        cutoff: Date,
        i: i64,
        transaction: Option<&str>,
        line: &CardLine,
    ) -> AppResult<()> {
        let text = serde_json::to_string(line).map_err(|e| AppError::Internal(e.to_string()))?;
        self.run(
            "INSERT INTO card_lines (account_id, cutoff, position, transaction_id, line)
                     VALUES (?1, ?2, ?3, ?4, ?5)",
            params![account_id, cutoff.to_string(), i, transaction, text],
        )?;
        Ok(())
    }

    fn import_card_detail(&self, id: &str, detail: &CardDetail, import_id: &str) -> AppResult<()> {
        self.write_detail(id, detail, Some(import_id))?;
        Ok(())
    }

    fn revert_card_import(&self, import_id: &str) -> AppResult<()> {
        for table in ["card_statements", "card_details", "cards"] {
            self.run(&format!("DELETE FROM {table} WHERE import_id = ?1"), [import_id])?;
        }

        Ok(())
    }
}
