//! What happens on each date: it is recorded once, linked to what already existed, or skipped.
use super::{PastOccurrence, Stored, find, set_price};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::transactions::{self, TransactionInput};
use crate::{Reading, Writing};
use jiff::civil::Date;
use serde::{Deserialize, Serialize};
use ts_rs::TS;
use uuid::Uuid;

/// What stops an automatic one from being recorded without asking.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "schedules/")]
pub enum Issue {
    AccountArchived,
    /// The account was already reconciled up to a later date.
    ClosedPeriod,
    /// There is a transaction that may be the same one.
    PossibleDuplicate,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct Candidate {
    pub transaction_id: String,
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    pub description: String,
}

/// The bank charged something other than what Keel recorded.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct Mismatch {
    #[ts(type = "string")]
    pub date: Date,
    pub recorded: i64,
    pub charged: Candidate,
}

#[derive(Debug, Deserialize, TS)]
#[serde(tag = "action", rename_all = "snake_case")]
#[ts(export, export_to = "schedules/")]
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

pub struct Found {
    pub candidate: Candidate,
    pub exact: bool,
    pub imported: bool,
}
/// Whether the text has those words whole: "gas" is not in "gasolina", but it is in "GAS*8812".
pub fn contains_words(text: &str, words: &str) -> bool {
    text.match_indices(words).any(|(i, m)| {
        let before = text[..i].chars().next_back();
        let after = text[i + m.len()..].chars().next();
        !m.is_empty() && ![before, after].into_iter().flatten().any(char::is_alphanumeric)
    })
}

pub fn candidate(
    c: &dyn Reading,
    s: &Stored,
    date: Date,
    amount: i64,
) -> AppResult<Option<Candidate>> {
    Ok(c.matching_charges(s, date, amount)?.into_iter().next().map(|f| f.candidate))
}

pub fn issue(
    c: &dyn Reading,
    s: &Stored,
    date: Date,
    has_candidate: bool,
) -> AppResult<Option<Issue>> {
    Ok(c.schedule_issue(s, date)?.or_else(|| has_candidate.then_some(Issue::PossibleDuplicate)))
}
/// The last one recorded here that the bank has not confirmed, next to another that came from the
/// bank with its name and a different amount.
pub fn mismatch(c: &dyn Reading, s: &Stored) -> AppResult<Option<Mismatch>> {
    let last = c.last_unverified(s)?;
    let Some((date, day, recorded)) = last else { return Ok(None) };
    let found = c.matching_charges(
        s,
        day.parse().map_err(|_| AppError::Internal(format!("stored date: {day}")))?,
        recorded,
    )?;
    Ok(found.into_iter().find(|f| f.imported && !f.exact).map(|f| Mismatch {
        date: date.parse().unwrap_or(f.candidate.date),
        recorded,
        charged: f.candidate,
    }))
}

pub trait OccurrenceReads {
    fn matching_charges(&self, s: &Stored, date: Date, amount: i64) -> AppResult<Vec<Found>>;
    fn schedule_issue(&self, s: &Stored, date: Date) -> AppResult<Option<Issue>>;
    fn last_unverified(&self, s: &Stored) -> AppResult<Option<(String, String, i64)>>;
    fn occurrence_history(&self, id: &str) -> AppResult<Vec<PastOccurrence>>;
    fn prior_occurrence(&self, id: &str, date: Date)
    -> AppResult<Option<(String, Option<String>)>>;
    fn already_linked(&self, tx: &str) -> AppResult<bool>;
    fn linked_amount(&self, s: &Stored, tx: &str) -> AppResult<i64>;
}

pub trait OccurrenceWrites {
    fn resolve_occurrence(
        &self,
        id: &str,
        date: Date,
        status: &str,
        transaction_id: Option<&str>,
        now: i64,
    ) -> AppResult<()>;
    fn forget_occurrence(
        &self,
        id: &str,
        date: Date,
        created: Option<&str>,
        now: i64,
    ) -> AppResult<()>;
}

mod changes;
pub use changes::*;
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
