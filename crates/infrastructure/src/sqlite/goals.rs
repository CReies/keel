mod writes;
use super::Sqlite;
use crate::error::{ApiError, ApiResult};
use crate::prices::stored_date;
use jiff::civil::Date;
use keel_application::error::AppResult;
use keel_application::goals::{GoalKind, GoalReads, GoalShare, Stored};
use keel_domain::goals::Share;
use keel_domain::money::{Currency, rate::Rate};
use rusqlite::Connection;

impl GoalReads for Sqlite<'_> {
    fn goals(&self) -> AppResult<Vec<Stored>> {
        Ok(load(self.0)?)
    }

    fn has_goal(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM goals WHERE id = ?1", [id])
    }

    fn purchase(&self, id: &str) -> AppResult<Option<(Date, String)>> {
        let row: Option<(String, String)> = self.one(
            "SELECT m.date, a.currency FROM transactions m
                     JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
                     JOIN accounts a ON a.id = p.account_id
                     WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = 'expense' LIMIT 1",
            [id],
            |f| Ok((f.get(0)?, f.get(1)?)),
        )?;
        row.map(|(day, currency)| Ok((stored_date(&day)?, currency))).transpose()
    }

    fn cost(&self, id: &str) -> AppResult<Option<i64>> {
        Ok(self.one(
            "SELECT -sum(p.amount) FROM transactions m JOIN entries p ON p.transaction_id = m.id
         WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = 'expense' AND p.role = 'main'",
            [id], |f| f.get::<_, Option<i64>>(0),
        )?.flatten())
    }
}

fn internal(e: impl ToString) -> ApiError {
    ApiError::Internal(e.to_string())
}

/// The emergency fund takes first, then what has the nearest date, then the oldest.
const ORDER: &str = "kind <> 'emergency', deadline IS NULL, deadline, created_at, id";

fn load(c: &Connection) -> ApiResult<Vec<Stored>> {
    let mut shares = c.prepare_cached(
        "SELECT account_id, amount, percent FROM goal_shares WHERE goal_id = ?1 ORDER BY account_id",
    )?;
    let mut milestones =
        c.prepare_cached("SELECT value FROM goal_milestones WHERE goal_id = ?1 ORDER BY value")?;
    let mut s = c.prepare_cached(&format!(
        "SELECT id, version, name, kind, currency, target, months, deadline, closed_on,
                closed_amount, transaction_id, recorded FROM goals ORDER BY {ORDER}"
    ))?;
    let mut rows = s.query([])?;
    let mut list = vec![];
    while let Some(f) = rows.next()? {
        let id: String = f.get(0)?;
        let date = |i: usize| -> ApiResult<Option<Date>> {
            f.get::<_, Option<String>>(i)?.as_deref().map(stored_date).transpose()
        };
        let currency: String = f.get(4)?;
        let mut own = vec![];
        let mut found = shares.query([&id])?;
        while let Some(x) = found.next()? {
            let share = match (x.get::<_, Option<i64>>(1)?, x.get::<_, Option<String>>(2)?) {
                (Some(amount), _) => Share::Amount { amount },
                (None, percent) => Share::Percent {
                    percent: percent
                        .as_deref()
                        .and_then(Rate::parse)
                        .ok_or_else(|| internal("stored percentage"))?,
                },
            };
            own.push(GoalShare { account_id: x.get(0)?, share });
        }
        list.push(Stored {
            version: f.get(1)?,
            name: f.get(2)?,
            kind: if f.get_ref(3)?.as_str().map_err(internal)? == "emergency" {
                GoalKind::Emergency
            } else {
                GoalKind::Saving
            },
            currency: Currency::from_code(&currency).ok_or_else(|| internal(&currency))?,
            target: f.get(5)?,
            months: f.get(6)?,
            deadline: date(7)?,
            closed_on: date(8)?,
            closed_amount: f.get(9)?,
            transaction_id: f.get(10)?,
            recorded: f.get(11)?,
            shares: own,
            milestones: milestones.query_map([&id], |x| x.get(0))?.collect::<Result<_, _>>()?,
            id,
        });
    }
    Ok(list)
}

/// The account no longer holds money for any goal.
pub(super) fn release(c: &Sqlite<'_>, account: &str) -> AppResult<()> {
    c.run(
        "UPDATE goals SET version = version + 1
         WHERE id IN (SELECT goal_id FROM goal_shares WHERE account_id = ?1)",
        [account],
    )?;
    c.run("DELETE FROM goal_shares WHERE account_id = ?1", [account])?;
    Ok(())
}
