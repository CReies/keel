use super::Sqlite;
use keel_application::error::{AppResult, ErrorCode};
use keel_application::loans::{LoanEdit, LoanWrites, Terms};
use rusqlite::params;

fn become_kind(c: &Sqlite<'_>, id: &str, kind: &str, now: i64) -> AppResult<()> {
    c.run(
        "UPDATE transactions SET kind = ?2, version = version + 1, updated_at = ?3 WHERE id = ?1",
        params![id, kind, now],
    )?;
    Ok(())
}

impl LoanWrites for Sqlite<'_> {
    fn add_loan(&self, id: &str, d: &Terms) -> AppResult<()> {
        self.run(
            "INSERT INTO loans (account_id, direction, annual, due, installment)
             VALUES (?1, ?2, ?3, ?4, ?5)",
            params![
                id,
                d.direction.code(),
                d.annual.map(|r| r.to_string()),
                d.due.map(|x| x.to_string()),
                d.installment
            ],
        )?;

        Ok(())
    }

    fn edit_loan(&self, id: &str, name: &str, d: &LoanEdit) -> AppResult<()> {
        self.run_unique(
            "UPDATE accounts SET name = ?2, archived = ?3, version = version + 1 WHERE id = ?1",
            params![id, name, d.archived],
            ErrorCode::AccountNameTaken,
        )?;
        self.run(
            "UPDATE loans SET annual = ?2, due = ?3 WHERE account_id = ?1",
            params![id, d.annual.map(|r| r.to_string()), d.due.map(|x| x.to_string())],
        )?;
        Ok(())
    }

    fn set_installment(&self, id: &str, installment: Option<i64>) -> AppResult<()> {
        self.run(
            "UPDATE loans SET installment = ?2 WHERE account_id = ?1",
            params![id, installment],
        )?;

        Ok(())
    }

    fn remove_loan(&self, id: &str) -> AppResult<()> {
        // Whatever is left of it here is its own: the opening, its transfer and what was deleted.
        self.run(
            "DELETE FROM transactions WHERE id IN (SELECT transaction_id FROM entries WHERE account_id = ?1)",
            [id],
        )?;
        self.run("DELETE FROM accounts WHERE id = ?1", [id])?;

        Ok(())
    }

    fn link_movement(
        &self,
        id: &str,
        loan: &str,
        was: Option<(&str, Option<&str>)>,
    ) -> AppResult<()> {
        self.run(
            "INSERT INTO loan_movements (transaction_id, loan_id, was, category_id)
             VALUES (?1, ?2, ?3, ?4)",
            params![id, loan, was.map(|w| w.0), was.and_then(|w| w.1)],
        )?;
        Ok(())
    }

    fn convert_movement(
        &self,
        id: &str,
        entry: i64,
        sides: [(&str, i64); 2],
        now: i64,
    ) -> AppResult<()> {
        self.run("DELETE FROM entries WHERE id = ?1", [entry])?;

        for (account, amount) in sides {
            self.run(
                "INSERT INTO entries (transaction_id, account_id, amount, role)
                     VALUES (?1, ?2, ?3, 'main')",
                params![id, account, amount],
            )?;
        }

        become_kind(self, id, "transfer", now)
    }

    /// Gives a movement that already existed back what it was. Returns whether it was one.
    fn detach(&self, loan: &str, id: &str, now: i64) -> AppResult<bool> {
        let was: Option<(Option<String>, Option<String>)> = self.one(
            "SELECT was, category_id FROM loan_movements WHERE transaction_id = ?1",
            [id],
            |f| Ok((f.get(0)?, f.get(1)?)),
        )?;
        let Some((Some(kind), category)) = was else { return Ok(false) };
        self.run("DELETE FROM entries WHERE transaction_id = ?1 AND account_id = ?2", [id, loan])?;
        self.run(
            "UPDATE entries SET category_id = ?2 WHERE transaction_id = ?1 AND role = 'main'",
            params![id, category],
        )?;
        become_kind(self, id, &kind, now)?;
        // Its interest goes with it.
        self.run("DELETE FROM loan_movements WHERE transaction_id = ?1", [id])?;
        Ok(true)
    }

    fn clear_interest(&self, payment: &str) -> AppResult<()> {
        let previous: Option<String> = self
            .one(
                "SELECT interest_id FROM loan_movements WHERE transaction_id = ?1",
                [payment],
                |f| f.get(0),
            )?
            .flatten();
        if let Some(previous) = previous {
            self.run("DELETE FROM transactions WHERE id = ?1", [previous])?;
        }

        Ok(())
    }

    fn link_interest(&self, payment: &str, loan: &str, id: &str) -> AppResult<()> {
        self.run(
            "INSERT INTO loan_movements (transaction_id, loan_id, interest_id) VALUES (?1, ?2, ?3)
         ON CONFLICT (transaction_id) DO UPDATE SET interest_id = excluded.interest_id",
            params![payment, loan, id],
        )?;
        Ok(())
    }

    fn forget_payment(&self, tx: &str, now: i64) -> AppResult<()> {
        self.run(
            "UPDATE transactions SET deleted_at = ?2, updated_at = ?2, version = version + 1
                 WHERE id = ?1 AND deleted_at IS NULL",
            params![tx, now],
        )?;

        Ok(())
    }
}
