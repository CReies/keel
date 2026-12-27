mod occurrences;
use super::Sqlite;
use crate::error::{ApiError, ApiResult};
use jiff::civil::Date;
use keel_application::{
    error::{AppError, AppResult},
    schedules::*,
};
use keel_domain::{money::Currency, schedules::Price, transactions::TransactionKind};
use rusqlite::{Connection, params};
fn internal(e: impl ToString) -> ApiError {
    ApiError::Internal(e.to_string())
}

fn stored_date(text: &str) -> ApiResult<Date> {
    text.parse().map_err(|_| internal(format!("stored date: {text}")))
}

/// All of them, or just one, by name.
fn load(c: &Connection, id: Option<&str>) -> ApiResult<Vec<Stored>> {
    let mut s = c.prepare_cached(
        "SELECT s.id, s.version, s.name, s.kind, s.account_id, s.to_account_id, s.category_id,
                s.charges_gmf, s.subscription, s.automatic_from, s.recurrence, s.status,
                s.stopped_from, a.currency, a.role = 'card'
         FROM schedules s JOIN accounts a ON a.id = s.account_id
         WHERE ?1 IS NULL OR s.id = ?1 ORDER BY s.name COLLATE NOCASE, s.id",
    )?;
    let mut prices = c.prepare_cached(
        "SELECT from_date, amount FROM schedule_prices WHERE schedule_id = ?1 ORDER BY from_date",
    )?;
    let mut resolved =
        c.prepare_cached("SELECT date FROM schedule_occurrences WHERE schedule_id = ?1")?;
    let mut rows = s.query([id])?;
    let mut list = vec![];
    while let Some(f) = rows.next()? {
        let id: String = f.get(0)?;
        let date = |i: usize| -> ApiResult<Option<Date>> {
            f.get::<_, Option<String>>(i)?.as_deref().map(stored_date).transpose()
        };
        let (kind, status) = (f.get::<_, String>(3)?, f.get::<_, String>(11)?);
        let currency: String = f.get(13)?;
        let prices = prices
            .query_map([&id], |x| Ok((x.get::<_, String>(0)?, x.get(1)?)))?
            .map(|r| {
                let (from, amount) = r?;
                Ok(Price { from: stored_date(&from)?, amount })
            })
            .collect::<ApiResult<_>>()?;
        let resolved = resolved
            .query_map([&id], |x| x.get::<_, String>(0))?
            .map(|r| stored_date(&r?))
            .collect::<ApiResult<_>>()?;
        list.push(Stored {
            version: f.get(1)?,
            name: f.get(2)?,
            kind: TransactionKind::from_code(&kind).ok_or_else(|| internal(&kind))?,
            account_id: f.get(4)?,
            to_account_id: f.get(5)?,
            category_id: f.get(6)?,
            charges_gmf: f.get(7)?,
            subscription: f.get(8)?,
            automatic_from: date(9)?,
            recurrence: serde_json::from_str(f.get_ref(10)?.as_str().map_err(internal)?)
                .map_err(internal)?,
            status: ScheduleStatus::from_code(&status).ok_or_else(|| internal(&status))?,
            stopped_from: date(12)?,
            currency: Currency::from_code(&currency).ok_or_else(|| internal(&currency))?,
            on_card: f.get(14)?,
            id,
            prices,
            resolved,
        });
    }
    Ok(list)
}

impl ScheduleReads for Sqlite<'_> {
    fn schedules(&self, id: Option<&str>) -> AppResult<Vec<Stored>> {
        Ok(load(self.0, id)?)
    }

    fn has_schedule(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM schedules WHERE id = ?1", [id])
    }

    fn transfer_involves_card(&self, source: &str, target: &str) -> AppResult<bool> {
        self.exists(
            "SELECT 1 FROM accounts WHERE id IN (?1, ?2) AND role = 'card'",
            [source, target],
        )
    }

    fn has_schedule_history(&self, id: &str) -> AppResult<bool> {
        self.exists(
            "SELECT 1 FROM schedule_occurrences
                 WHERE schedule_id = ?1 AND transaction_id IS NOT NULL",
            [id],
        )
    }
}

impl ScheduleWrites for Sqlite<'_> {
    fn insert_schedule(&self, d: &NewSchedule, today: Date, now: i64) -> AppResult<()> {
        let r = &d.data.recurrence;
        self.run(
            "INSERT INTO schedules (id, name, kind, account_id, to_account_id, category_id,
               charges_gmf, subscription, automatic_from, recurrence, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)",
            params![
                d.id,
                d.data.name.trim(),
                d.data.kind.code(),
                d.data.account_id,
                d.data.to_account_id,
                d.data.category_id,
                d.data.charges_gmf,
                d.data.subscription && d.data.kind == TransactionKind::Expense,
                d.data.automatic.then(|| today.to_string()),
                serde_json::to_string(r).map_err(|e| AppError::Internal(e.to_string()))?,
                now
            ],
        )?;
        self.run(
            "INSERT INTO schedule_prices VALUES (?1, ?2, ?3)",
            params![d.id, r.start.to_string(), d.amount],
        )?;

        Ok(())
    }

    fn edit_schedule(
        &self,
        id: &str,
        d: &ScheduleData,
        automatic_from: Option<String>,
    ) -> AppResult<()> {
        self.run(
            "UPDATE schedules SET name = ?2, account_id = ?3, to_account_id = ?4, category_id = ?5,
               charges_gmf = ?6, subscription = ?7, automatic_from = ?8, recurrence = ?9,
               version = version + 1 WHERE id = ?1",
            params![
                id,
                d.name.trim(),
                d.account_id,
                d.to_account_id,
                d.category_id,
                d.charges_gmf,
                d.subscription && d.kind == TransactionKind::Expense,
                automatic_from,
                serde_json::to_string(&d.recurrence)
                    .map_err(|e| AppError::Internal(e.to_string()))?
            ],
        )?;

        Ok(())
    }

    fn replace_schedule_price(&self, id: &str, from: Date, change: Option<i64>) -> AppResult<()> {
        self.run(
            "DELETE FROM schedule_prices WHERE schedule_id = ?1 AND from_date >= ?2",
            params![id, from.to_string()],
        )?;
        if let Some(amount) = change {
            self.run(
                "INSERT INTO schedule_prices VALUES (?1, ?2, ?3)",
                params![id, from.to_string(), amount],
            )?;
        }
        self.run("UPDATE schedules SET version = version + 1 WHERE id = ?1", [id])?;

        Ok(())
    }

    fn change_schedule_status(
        &self,
        id: &str,
        d: &StatusInput,
        stopped_from: Option<String>,
    ) -> AppResult<()> {
        self.run(
            "UPDATE schedules SET status = ?2, stopped_from = ?3, version = version + 1
             WHERE id = ?1",
            params![id, d.status.code(), stopped_from],
        )?;

        Ok(())
    }

    fn remove_schedule(&self, id: &str) -> AppResult<()> {
        self.run("DELETE FROM schedules WHERE id = ?1", [id])?;

        Ok(())
    }
}
