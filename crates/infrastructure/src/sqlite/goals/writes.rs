use super::Sqlite;
use jiff::civil::Date;
use keel_application::error::{AppResult, ErrorCode};
use keel_application::goals::{GoalData, GoalKind, GoalShare, GoalWrites, NewGoal};
use keel_domain::goals::Share;
use rusqlite::params;

fn kind_code(kind: GoalKind) -> &'static str {
    match kind {
        GoalKind::Saving => "saving",
        GoalKind::Emergency => "emergency",
    }
}

impl GoalWrites for Sqlite<'_> {
    /// There is a single emergency fund open in each currency.
    fn insert_goal(&self, id: &str, name: &str, d: &NewGoal, now: i64) -> AppResult<()> {
        self.run_unique(
            "INSERT INTO goals (id, name, kind, currency, target, months, deadline, created_at)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)",
            params![
                id,
                name,
                kind_code(d.data.kind),
                d.currency.code(),
                d.data.target,
                d.data.months,
                d.data.deadline.map(|x| x.to_string()),
                now
            ],
            ErrorCode::EmergencyFundExists,
        )
    }
    fn edit_goal(&self, id: &str, name: &str, d: &GoalData) -> AppResult<()> {
        self.run_unique(
            "UPDATE goals SET name = ?2, kind = ?3, target = ?4, months = ?5, deadline = ?6,
               version = version + 1 WHERE id = ?1",
            params![
                id,
                name,
                kind_code(d.kind),
                d.target,
                d.months,
                d.deadline.map(|x| x.to_string())
            ],
            ErrorCode::EmergencyFundExists,
        )
    }
    fn replace_milestones(&self, id: &str, values: &[i64]) -> AppResult<()> {
        self.run("DELETE FROM goal_milestones WHERE goal_id = ?1", [id])?;

        for value in values {
            self.run("INSERT OR IGNORE INTO goal_milestones VALUES (?1, ?2)", params![id, value])?;
        }
        Ok(())
    }
    fn replace_shares(&self, id: &str, shares: &[GoalShare]) -> AppResult<()> {
        self.run("DELETE FROM goal_shares WHERE goal_id = ?1", [id])?;

        for s in shares {
            let (amount, percent) = match s.share {
                Share::Amount { amount } => (Some(amount), None),
                Share::Percent { percent } => (None, Some(percent.to_string())),
            };
            self.run(
                "INSERT INTO goal_shares VALUES (?1, ?2, ?3, ?4)",
                params![id, s.account_id, amount, percent],
            )?;
        }
        self.run("UPDATE goals SET version = version + 1 WHERE id = ?1", [id])?;

        Ok(())
    }
    fn finish_goal(
        &self,
        id: &str,
        date: Date,
        saved: i64,
        purchase_id: Option<&str>,
        recorded: bool,
    ) -> AppResult<()> {
        self.run(
            "UPDATE goals SET closed_on = ?2, closed_amount = ?3, transaction_id = ?4,
               recorded = ?5, version = version + 1 WHERE id = ?1",
            params![id, date.to_string(), saved, purchase_id, recorded],
        )?;

        Ok(())
    }
    fn cancel_purchase(&self, tx: &str, now: i64) -> AppResult<()> {
        self.run(
            "UPDATE transactions SET deleted_at = ?2, updated_at = ?2, version = version + 1
                 WHERE id = ?1 AND deleted_at IS NULL",
            params![tx, now],
        )?;

        Ok(())
    }
    fn reopen_goal(&self, id: &str) -> AppResult<()> {
        self.run_unique(
            "UPDATE goals SET closed_on = NULL, closed_amount = NULL, transaction_id = NULL,
               recorded = 0, version = version + 1 WHERE id = ?1",
            [id],
            ErrorCode::EmergencyFundExists,
        )
    }
    fn release_share(&self, id: &str, account: &str) -> AppResult<()> {
        self.run("DELETE FROM goal_shares WHERE goal_id = ?1 AND account_id = ?2", [id, account])?;

        Ok(())
    }
    fn remove_goal(&self, id: &str) -> AppResult<()> {
        self.run("DELETE FROM goals WHERE id = ?1", [id])?;

        Ok(())
    }
}
