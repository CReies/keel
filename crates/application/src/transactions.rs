//! What moves the money: each transaction with its entries, its tags and what it means for a card.

mod batch;
mod dto;
mod record;

pub use batch::{apply_batch, restore};
pub use dto::*;
pub use record::{change, create, edit, record};

use crate::accounts::AccountReads;
use crate::cards::{CardReads, CardWrites};
use crate::categories::CategoryReads;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::region::RegionReads;
use jiff::civil::Date;
use keel_domain::transactions::{Entry, EntryRole, TransactionKind};

/// How the entries of a transaction look from their accounts.
pub struct Sides {
    pub currencies: i64,
    pub on_card: bool,
}

/// None of them sees what was deleted, except where it says so.
pub trait TransactionReads {
    fn transaction(&self, id: &str) -> AppResult<Option<Transaction>>;
    /// The date and the id of the ones a filter asks for, from the most recent one, after another.
    fn matching(
        &self,
        filter: &TransactionFilter,
        after: Option<(&str, &str)>,
        limit: usize,
    ) -> AppResult<Vec<(String, String)>>;
    fn suggestions(&self, from: Date) -> AppResult<Suggestions>;
    fn sides(&self, id: &str) -> AppResult<Sides>;
    /// Also of what was deleted: a repeated request does not revive it.
    fn fingerprint_of(&self, id: &str) -> AppResult<Option<String>>;
    /// Also if it was deleted.
    fn is_stored(&self, id: &str) -> AppResult<bool>;
    /// Whether some of its accounts is archived, even if it was deleted.
    fn touches_archived(&self, id: &str) -> AppResult<bool>;
}

/// Each one writes a single thing: [`record`] and [`change`] put them together.
pub trait TransactionWrites {
    /// Without its entries nor its tags.
    fn add_transaction(&self, d: &TransactionInput, fingerprint: &str, now: i64) -> AppResult<()>;
    /// It is left without entries nor tags, with one more version.
    fn rewrite_transaction(&self, d: &TransactionInput, now: i64) -> AppResult<()>;
    /// `date` only if it is not the one of the transaction.
    fn add_entry(&self, id: &str, entry: &Entry, date: Option<Date>) -> AppResult<()>;
    fn add_tag(&self, id: &str, name: &str) -> AppResult<()>;
    fn categorize(&self, id: &str, category: Option<&str>) -> AppResult<()>;
    fn move_to_date(&self, id: &str, date: Date) -> AppResult<()>;
    /// Marks or unmarks it as seen in the statement of the account.
    fn verify(&self, id: &str, account: &str, verified: bool) -> AppResult<()>;
    /// It is kept flagged: a repeated request does not revive it.
    fn delete_transaction(&self, id: &str, now: i64) -> AppResult<()>;
    /// `false` if it was not deleted.
    fn restore_transaction(&self, id: &str, now: i64) -> AppResult<bool>;
    /// One more version.
    fn touch_transaction(&self, id: &str, now: i64) -> AppResult<()>;
}

/// All that saving a transaction needs. The modules that record their own ask for this.
pub trait Recording:
    TransactionReads
    + TransactionWrites
    + AccountReads
    + CategoryReads
    + CardReads
    + CardWrites
    + RegionReads
{
}
impl<S> Recording for S where
    S: TransactionReads
        + TransactionWrites
        + AccountReads
        + CategoryReads
        + CardReads
        + CardWrites
        + RegionReads
        + ?Sized
{
}

pub fn find(s: &(impl TransactionReads + ?Sized), id: &str) -> AppResult<Transaction> {
    s.transaction(id)?.ok_or(AppError::NotFound(ErrorCode::TransactionNotFound))
}

pub fn suggestions(s: &(impl TransactionReads + ?Sized), today: Date) -> AppResult<Suggestions> {
    let from = today
        .checked_sub(jiff::Span::new().days(90))
        .map_err(|x| AppError::Internal(x.to_string()))?;
    s.suggestions(from)
}

/// Each page says where the next one begins.
pub fn list(
    s: &(impl TransactionReads + ?Sized),
    f: &TransactionFilter,
) -> AppResult<TransactionPage> {
    let limit = f.limit.unwrap_or(50).clamp(1, 200) as usize;
    let after = match f.before.as_deref().map(|a| a.split_once('|')) {
        Some(None) => return Err(AppError::Invalid(ErrorCode::InvalidPage)),
        after => after.flatten(),
    };
    let mut rows = s.matching(f, after, limit + 1)?;
    let mut next = None;
    if rows.len() > limit {
        rows.truncate(limit);
        next = rows.last().map(|(date, id)| format!("{date}|{id}"));
    }
    let transactions = rows.iter().map(|(_, id)| find(s, id)).collect::<AppResult<_>>()?;
    Ok(TransactionPage { transactions, next })
}

/// A saved transaction as it would be typed, and its version. `None` if it is split: that needs the form.
pub fn as_input(
    s: &(impl TransactionReads + ?Sized),
    id: &str,
) -> AppResult<Option<(TransactionInput, i64)>> {
    let t = find(s, id)?;
    let date = |text: &str| -> AppResult<Date> {
        text.parse().map_err(|_| AppError::Internal(format!("wrong date: {text}")))
    };
    let mains: Vec<_> = t.entries.iter().filter(|p| p.role == EntryRole::Main).collect();
    let (source, target) = match (t.kind, mains.as_slice()) {
        (TransactionKind::Expense | TransactionKind::Income, [one]) => (*one, None),
        (TransactionKind::Transfer, [a, b]) if a.amount < 0 => (*a, Some(*b)),
        (TransactionKind::Transfer, [a, b]) => (*b, Some(*a)),
        _ => return Ok(None),
    };
    let sides = s.sides(id)?;
    let amount = if t.kind == TransactionKind::Income { source.amount } else { -source.amount };
    let mut d =
        TransactionInput::new(t.id, date(&t.date)?, t.kind, source.account_id.clone(), amount);
    if let Some(p) = target {
        d.to_amount = (sides.currencies > 1).then_some(p.amount);
        d.to_account_id = Some(p.account_id.clone());
        d.to_date = p.date.as_deref().map(date).transpose()?;
    } else {
        d.category_id.clone_from(&source.category_id);
    }
    d.charges_gmf = t.entries.iter().any(|p| p.role == EntryRole::Gmf);
    // One that is no longer on a card may still have what it was there.
    d.card = t.card.filter(|_| sides.on_card);
    (d.description, d.note, d.tags) = (t.description, t.note, t.tags);
    Ok(Some((d, t.version)))
}
