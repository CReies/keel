//! What happens on each date: it is recorded once, linked to what already existed, or skipped.

use super::{OccurrenceStatus, PastOccurrence, Stored, find, load, set_price, stored_date};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::web::JsonBody;
use crate::{AppState, Hub, schedules::ScheduleDetail};
use axum::{Json, extract::Path};
use jiff::{ToSpan, civil::Date};
use keel_application::transactions::{self, TransactionInput};
use keel_domain::text::normalize;
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use std::time::Duration;
use ts_rs::TS;
use uuid::Uuid;

/// What stops an automatic one from being recorded without asking.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum Issue {
    AccountArchived,
    /// The account was already reconciled up to a later date.
    ClosedPeriod,
    /// There is a transaction that may be the same one.
    PossibleDuplicate,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct Candidate {
    pub transaction_id: String,
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    pub description: String,
}

/// The bank charged something other than what Keel recorded.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Mismatch {
    #[ts(type = "string")]
    pub date: Date,
    pub recorded: i64,
    pub charged: Candidate,
}

#[derive(Debug, Deserialize, TS)]
#[serde(tag = "action", rename_all = "snake_case")]
#[ts(export)]
pub enum Resolution {
    Record {
        #[ts(type = "string")]
        date: Date,
        amount: i64,
        /// The amount becomes the price from here on.
        update_price: bool,
    },
    /// It is a transaction that already exists.
    Link {
        transaction_id: String,
        update_price: bool,
    },
    Skip,
}

/// Days around the due date within which a bank may post a charge.
const NEARBY: i32 = 5;

struct Found {
    candidate: Candidate,
    exact: bool,
    imported: bool,
}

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

/// Whether the text has those words whole: "gas" is not in "gasolina", but it is in "GAS*8812".
fn contains_words(text: &str, words: &str) -> bool {
    text.match_indices(words).any(|(i, m)| {
        let before = text[..i].chars().next_back();
        let after = text[i + m.len()..].chars().next();
        !m.is_empty() && ![before, after].into_iter().flatten().any(char::is_alphanumeric)
    })
}

pub fn candidate(
    c: &Connection,
    s: &Stored,
    date: Date,
    amount: i64,
) -> ApiResult<Option<Candidate>> {
    Ok(similar(c, s, date, amount)?.into_iter().next().map(|f| f.candidate))
}

pub fn issue(
    c: &Connection,
    s: &Stored,
    date: Date,
    has_candidate: bool,
) -> ApiResult<Option<Issue>> {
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
        has_candidate.then_some(Issue::PossibleDuplicate)
    })
}

/// The last one recorded here that the bank has not confirmed, next to another that came from the
/// bank with its name and a different amount.
pub fn mismatch(c: &Connection, s: &Stored) -> ApiResult<Option<Mismatch>> {
    let last: Option<(String, String, i64)> = c
        .prepare_cached(
            "SELECT o.date, m.date, abs((SELECT sum(amount) FROM entries p
                      WHERE p.transaction_id = m.id AND p.account_id = ?2 AND p.role = 'main'))
             FROM schedule_occurrences o
             JOIN transactions m ON m.id = o.transaction_id AND m.deleted_at IS NULL
             WHERE o.schedule_id = ?1 AND o.status = 'recorded'
               AND o.date = (SELECT max(date) FROM schedule_occurrences
                             WHERE schedule_id = ?1 AND transaction_id IS NOT NULL)
               AND NOT EXISTS (SELECT 1 FROM verified v WHERE v.transaction_id = m.id)",
        )?
        .query_row([&s.id, &s.account_id], |f| {
            Ok((f.get(0)?, f.get(1)?, f.get::<_, Option<i64>>(2)?.unwrap_or(0)))
        })
        .optional()?;
    let Some((date, day, recorded)) = last else { return Ok(None) };
    let found = similar(c, s, stored_date(&day)?, recorded)?;
    Ok(found.into_iter().find(|f| f.imported && !f.exact).map(|f| Mismatch {
        date: stored_date(&date).unwrap_or(f.candidate.date),
        recorded,
        charged: f.candidate,
    }))
}

pub fn history(c: &Connection, id: &str) -> ApiResult<Vec<PastOccurrence>> {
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

/// Marks a date as resolved. The key of the table rejects a second time.
pub fn resolve_as(
    c: &Connection,
    id: &str,
    date: Date,
    status: &str,
    transaction_id: Option<&str>,
    now: i64,
) -> ApiResult<()> {
    c.prepare_cached("INSERT INTO schedule_occurrences VALUES (?1, ?2, ?3, ?4, ?5)")?
        .execute(params![id, date.to_string(), status, transaction_id, now])?;
    Ok(())
}

/// Creates the transaction and resolves the date, both or neither.
fn record(
    c: &Connection,
    s: &Stored,
    due: Date,
    date: Date,
    amount: i64,
    now: i64,
) -> ApiResult<()> {
    let id = Uuid::now_v7().to_string();
    let d = TransactionInput {
        to_account_id: s.to_account_id.clone(),
        category_id: s.category_id.clone(),
        description: s.name.clone(),
        charges_gmf: s.charges_gmf,
        ..TransactionInput::new(id.clone(), date, s.kind, s.account_id.clone(), amount)
    };
    transactions::record(&Sqlite(c), &d, now)?;
    resolve_as(c, &s.id, due, "recorded", Some(&id), now)
}

/// Whether it falls on that date and it can be answered: it already arrived or it is the next one.
fn is_open(s: &Stored, date: Date, today: Date) -> bool {
    s.agenda().open().take_while(|d| *d <= date).any(|d| d == date)
        && (date <= today || s.agenda().next(today) == Some(date))
}

pub async fn resolve(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
    JsonBody(r): JsonBody<Resolution>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, now, edited) = (e.clock.today(), e.clock.seconds(), id.clone());
    e.db.write(move |c| answer(c, &id, date, &r, today, now)).await?;
    super::show(e, Path(edited)).await
}

fn answer(
    c: &Connection,
    id: &str,
    date: Date,
    r: &Resolution,
    today: Date,
    now: i64,
) -> ApiResult<()> {
    let s = find(c, id)?;
    let prior: Option<(String, Option<String>)> = c
        .prepare_cached(
            "SELECT status, transaction_id FROM schedule_occurrences
             WHERE schedule_id = ?1 AND date = ?2",
        )?
        .query_row([id, &date.to_string()], |f| Ok((f.get(0)?, f.get(1)?)))
        .optional()?;
    match (r, prior) {
        (_, None) if !is_open(&s, date, today) => {
            return Err(ApiError::NotFound(ErrorCode::OccurrenceNotFound));
        }
        // Confirming twice, or from two devices, is the same as once.
        (Resolution::Record { .. }, Some((_, Some(_)))) => return Ok(()),
        (Resolution::Skip, Some((status, _))) if status == "skipped" => return Ok(()),
        (Resolution::Link { transaction_id, .. }, Some((_, Some(tx)))) if tx == *transaction_id => {
            return Ok(());
        }
        // The bank's transaction takes the place of the one recorded here.
        (Resolution::Link { .. }, Some((status, Some(tx)))) if status == "recorded" => {
            forget(c, id, date, Some(&tx), now)?;
        }
        (_, Some(_)) => return Err(ApiError::Conflict(ErrorCode::OccurrenceResolved)),
        (_, None) => {}
    }
    let (amount, update_price) = match r {
        Resolution::Record { date: day, amount, update_price } => {
            super::check_amount(*amount)?;
            record(c, &s, date, *day, *amount, now)?;
            (*amount, *update_price)
        }
        Resolution::Link { transaction_id, update_price } => {
            (link(c, &s, date, transaction_id, now)?, *update_price)
        }
        Resolution::Skip => {
            resolve_as(c, id, date, "skipped", None, now)?;
            return Ok(());
        }
    };
    if update_price {
        // Later dates already resolved keep their price.
        let s = find(c, id)?;
        let last = s.last_resolved().unwrap_or(date);
        let from =
            if last == date { Some(date) } else { s.agenda().open().find(|open| *open > last) };
        if let Some(from) = from {
            set_price(c, &s, from, amount)?;
        }
    }
    Ok(())
}

fn link(c: &Connection, s: &Stored, date: Date, tx: &str, now: i64) -> ApiResult<i64> {
    let taken = c
        .prepare_cached("SELECT 1 FROM schedule_occurrences WHERE transaction_id = ?1")?
        .exists([tx])?;
    if taken {
        return Err(ApiError::Conflict(ErrorCode::TransactionLinked));
    }
    let amount: i64 = c
        .prepare_cached(
            "SELECT abs(coalesce(sum(p.amount), 0)) FROM transactions m
             JOIN entries p ON p.transaction_id = m.id AND p.role = 'main' AND p.account_id = ?2
             WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = ?3",
        )?
        .query_row(params![tx, s.account_id, s.kind.code()], |f| f.get(0))?;
    if amount == 0 {
        return Err(ApiError::Invalid(ErrorCode::TransactionDoesNotMatch));
    }
    resolve_as(c, &s.id, date, "linked", Some(tx), now)?;
    Ok(amount)
}

/// Opens a date again. The transaction it had created is deleted; one that was only linked stays.
fn forget(c: &Connection, id: &str, date: Date, created: Option<&str>, now: i64) -> ApiResult<()> {
    c.execute(
        "DELETE FROM schedule_occurrences WHERE schedule_id = ?1 AND date = ?2",
        [id, &date.to_string()],
    )?;
    if let Some(tx) = created {
        c.execute(
            "UPDATE transactions SET deleted_at = ?2, version = version + 1, updated_at = ?2
             WHERE id = ?1 AND deleted_at IS NULL",
            params![tx, now],
        )?;
    }
    Ok(())
}

/// Undoes the answer given to a date.
pub async fn reopen(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, now, edited) = (e.clock.today(), e.clock.seconds(), id.clone());
    e.db.write(move |c| {
        let row: Option<(String, Option<String>)> = c
            .prepare_cached(
                "SELECT status, transaction_id FROM schedule_occurrences
                 WHERE schedule_id = ?1 AND date = ?2",
            )?
            .query_row([&id, &date.to_string()], |f| Ok((f.get(0)?, f.get(1)?)))
            .optional()?;
        let Some((status, tx)) = row else { return Ok(()) };
        forget(c, &id, date, tx.as_deref().filter(|_| status == "recorded"), now)?;
        // It may no longer belong to its dates: then there is nothing to go back to.
        if is_open(&find(c, &id)?, date, today) {
            Ok(())
        } else {
            Err(ApiError::NotFound(ErrorCode::OccurrenceNotFound))
        }
    })
    .await?;
    super::refreshed(e, edited).await
}

/// Records the automatic ones that arrived, including those of the days Keel was off.
/// Each one goes in its own transaction: one that fails does not hold back the others.
pub async fn catch_up(e: &AppState) -> ApiResult<usize> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let due: Vec<(String, Date)> =
        e.db.read(move |c| {
            let list = load(c, None)?;
            Ok(list
                .iter()
                .flat_map(|s| {
                    let from = s.automatic_from;
                    let dates = from.map(|_| s.agenda().pending(today)).unwrap_or_default();
                    dates
                        .into_iter()
                        .filter(move |d| from.is_some_and(|f| *d >= f))
                        .map(|d| (s.id.clone(), d))
                })
                .collect())
        })
        .await?;
    let mut recorded = 0;
    for (id, date) in due {
        let name = id.clone();
        let done =
            e.db.write(move |c| {
                // Someone may have answered it since it was read.
                let s = find(c, &id)?;
                if s.automatic_from.is_none() || !is_open(&s, date, today) {
                    return Ok(false);
                }
                let amount = s.price(date);
                let has_candidate = !similar(c, &s, date, amount)?.is_empty();
                if issue(c, &s, date, has_candidate)?.is_some() {
                    return Ok(false);
                }
                record(c, &s, date, date, amount, now)?;
                Ok(true)
            })
            .await;
        match done {
            Ok(done) => recorded += usize::from(done),
            Err(x) => tracing::error!(schedule = %name, %date, error = %x, "could not record it"),
        }
    }
    Ok(recorded)
}

/// Checks at startup and every few minutes, so nothing depends on the machine being on at midnight.
pub async fn watch(h: Hub) {
    loop {
        for e in h.people().await {
            match catch_up(&e).await {
                Ok(0) => {}
                Ok(n) => tracing::info!(n, "scheduled transactions recorded"),
                Err(x) => tracing::error!(error = %x, "scheduled transactions failed"),
            }
        }
        tokio::time::sleep(Duration::from_secs(5 * 60)).await;
    }
}

#[cfg(test)]
mod tests {
    use super::contains_words;

    #[test]
    fn finds_the_name_as_banks_write_it() {
        assert!(contains_words("streamly.com 8812", "streamly"));
        assert!(contains_words("pago*music premium", "music premium"));
        assert!(contains_words("gasolina y gas", "gas"));
        assert!(!contains_words("gasolina", "gas"));
        assert!(!contains_words("algo", ""));
    }
}
