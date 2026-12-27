use super::{Sqlite, stored_date};
use crate::error::ApiResult;
use jiff::{ToSpan, civil::Date};
use keel_application::{
    error::AppResult,
    schedules::{
        OccurrenceStatus, PastOccurrence, Stored,
        occurrences::{Candidate, Found, Issue, OccurrenceReads, OccurrenceWrites, contains_words},
    },
};
use keel_domain::{text::normalize, transactions::TransactionKind};
use rusqlite::{Connection, params};
/// Days around the due date within which a bank may post a charge.
const NEARBY: i32 = 5;

/// Transactions of the same account and kind around a date that no schedule claims.
/// They have the same amount or carry its name, the most similar first.
fn similar(c: &Connection, s: &Stored, date: Date, amount: i64) -> ApiResult<Vec<Found>> {
    let sign = if s.kind == TransactionKind::Income { 1 } else { -1 };
    let mut q = c.prepare_cached(
        "SELECT m.id, m.date, ?6 * sum(p.amount) AS value, m.description, m.search_text,
                EXISTS (SELECT 1 FROM imported i WHERE i.entity_id = m.id
                        AND i.kind = 'transaction' AND i.effect = 'created')
         FROM transactions m
         JOIN entries p ON p.transaction_id = m.id AND p.account_id = ?1 AND p.role = 'main'
         WHERE m.deleted_at IS NULL AND m.kind = ?2 AND m.date BETWEEN ?3 AND ?4
           AND (?5 IS NULL OR EXISTS (
                 SELECT 1 FROM entries x WHERE x.transaction_id = m.id AND x.account_id = ?5))
           AND NOT EXISTS (SELECT 1 FROM schedule_occurrences o WHERE o.transaction_id = m.id)
         GROUP BY m.id HAVING value > 0
         ORDER BY value <> ?7, abs(julianday(m.date) - julianday(?8)), m.id",
    )?;
    let values = params![
        s.account_id,
        s.kind.code(),
        date.saturating_sub(NEARBY.days()).to_string(),
        date.saturating_add(NEARBY.days()).to_string(),
        s.to_account_id,
        sign,
        amount,
        date.to_string()
    ];
    let name = normalize(&s.name);
    let mut rows = q.query(values)?;
    let mut list = vec![];
    while let Some(f) = rows.next()? {
        let value: i64 = f.get(2)?;
        let text: String = f.get(4)?;
        if value != amount && !contains_words(&text, &name) {
            continue;
        }
        list.push(Found {
            candidate: Candidate {
                transaction_id: f.get(0)?,
                date: stored_date(&f.get::<_, String>(1)?)?,
                amount: value,
                description: f.get(3)?,
            },
            exact: value == amount,
            imported: f.get(5)?,
        });
    }
    Ok(list)
}

fn issue(c: &Connection, s: &Stored, date: Date) -> ApiResult<Option<Issue>> {
    let any = |sql: &str| -> ApiResult<bool> {
        Ok(c.prepare_cached(sql)?.exists(params![
            s.account_id,
            s.to_account_id,
            date.to_string()
        ])?)
    };
    Ok(if any("SELECT 1 FROM accounts WHERE id IN (?1, ?2) AND archived = 1 AND ?3 = ?3")? {
        Some(Issue::AccountArchived)
    } else if any("SELECT 1 FROM closings WHERE account_id IN (?1, ?2) AND date >= ?3")? {
        Some(Issue::ClosedPeriod)
    } else {
        None
    })
}

fn history(c: &Connection, id: &str) -> ApiResult<Vec<PastOccurrence>> {
    let mut s = c.prepare_cached(
        "SELECT o.date, o.status, o.transaction_id, m.deleted_at IS NOT NULL,
                (SELECT abs(sum(p.amount)) FROM entries p
                 WHERE p.transaction_id = m.id AND p.role = 'main'
                   AND p.account_id = (SELECT account_id FROM entries
                                       WHERE transaction_id = m.id ORDER BY id LIMIT 1))
         FROM schedule_occurrences o LEFT JOIN transactions m ON m.id = o.transaction_id
         WHERE o.schedule_id = ?1 ORDER BY o.date DESC",
    )?;
    let mut rows = s.query([id])?;
    let mut list = vec![];
    while let Some(f) = rows.next()? {
        let status: String = f.get(1)?;
        let transaction_id: Option<String> = f.get(2)?;
        let deleted = transaction_id.is_some() && f.get(3)?;
        list.push(PastOccurrence {
            date: stored_date(&f.get::<_, String>(0)?)?,
            status: match status.as_str() {
                _ if deleted => OccurrenceStatus::Deleted,
                "recorded" => OccurrenceStatus::Recorded,
                "linked" => OccurrenceStatus::Linked,
                "paused" => OccurrenceStatus::Paused,
                _ => OccurrenceStatus::Skipped,
            },
            transaction_id: transaction_id.filter(|_| !deleted),
            amount: f.get(4)?,
        });
    }
    Ok(list)
}

impl OccurrenceReads for Sqlite<'_> {
    fn matching_charges(&self, s: &Stored, date: Date, amount: i64) -> AppResult<Vec<Found>> {
        Ok(similar(self.0, s, date, amount)?)
    }

    fn schedule_issue(&self, s: &Stored, date: Date) -> AppResult<Option<Issue>> {
        Ok(issue(self.0, s, date)?)
    }

    fn last_unverified(&self, s: &Stored) -> AppResult<Option<(String, String, i64)>> {
        self.one(
            "SELECT o.date, m.date, abs((SELECT sum(amount) FROM entries p
                      WHERE p.transaction_id = m.id AND p.account_id = ?2 AND p.role = 'main'))
             FROM schedule_occurrences o
             JOIN transactions m ON m.id = o.transaction_id AND m.deleted_at IS NULL
             WHERE o.schedule_id = ?1 AND o.status = 'recorded'
               AND o.date = (SELECT max(date) FROM schedule_occurrences
                             WHERE schedule_id = ?1 AND transaction_id IS NOT NULL)
               AND NOT EXISTS (SELECT 1 FROM verified v WHERE v.transaction_id = m.id)",
            [&s.id, &s.account_id],
            |f| Ok((f.get(0)?, f.get(1)?, f.get::<_, Option<i64>>(2)?.unwrap_or(0))),
        )
    }

    fn occurrence_history(&self, id: &str) -> AppResult<Vec<PastOccurrence>> {
        Ok(history(self.0, id)?)
    }

    fn prior_occurrence(
        &self,
        id: &str,
        date: Date,
    ) -> AppResult<Option<(String, Option<String>)>> {
        self.one(
            "SELECT status, transaction_id FROM schedule_occurrences
             WHERE schedule_id = ?1 AND date = ?2",
            [id, &date.to_string()],
            |f| Ok((f.get(0)?, f.get(1)?)),
        )
    }

    fn already_linked(&self, tx: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM schedule_occurrences WHERE transaction_id = ?1", [tx])
    }

    fn linked_amount(&self, s: &Stored, tx: &str) -> AppResult<i64> {
        Ok(self
            .one(
                "SELECT abs(coalesce(sum(p.amount), 0)) FROM transactions m
             JOIN entries p ON p.transaction_id = m.id AND p.role = 'main' AND p.account_id = ?2
             WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = ?3",
                params![tx, s.account_id, s.kind.code()],
                |f| f.get(0),
            )?
            .unwrap_or(0))
    }
}

impl OccurrenceWrites for Sqlite<'_> {
    fn resolve_occurrence(
        &self,
        id: &str,
        date: Date,
        status: &str,
        transaction_id: Option<&str>,
        now: i64,
    ) -> AppResult<()> {
        self.run(
            "INSERT INTO schedule_occurrences VALUES (?1, ?2, ?3, ?4, ?5)",
            params![id, date.to_string(), status, transaction_id, now],
        )?;
        Ok(())
    }

    fn forget_occurrence(
        &self,
        id: &str,
        date: Date,
        created: Option<&str>,
        now: i64,
    ) -> AppResult<()> {
        self.run(
            "DELETE FROM schedule_occurrences WHERE schedule_id = ?1 AND date = ?2",
            [id, &date.to_string()],
        )?;
        if let Some(tx) = created {
            self.run(
                "UPDATE transactions SET deleted_at = ?2, version = version + 1, updated_at = ?2
             WHERE id = ?1 AND deleted_at IS NULL",
                params![tx, now],
            )?;
        }

        Ok(())
    }
}
