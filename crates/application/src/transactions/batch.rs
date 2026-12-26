use super::record::add_tags;
use super::{
    Batch, BatchChange, BatchResult, RestoreInput, Transaction, TransactionReads,
    TransactionWrites, find,
};
use crate::categories::{self, CategoryReads};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use keel_domain::transactions::{EntryRole, TransactionKind};

const MAX_BATCH: usize = 500;

/// What a change did with a transaction.
#[derive(PartialEq)]
enum Done {
    Changed,
    /// Applied, but its version stays the same.
    Confirmed,
    Skipped,
}

/// All or nothing: if a transaction changed elsewhere, none is modified.
pub fn apply_batch(
    s: &(impl TransactionReads + TransactionWrites + CategoryReads + ?Sized),
    d: &Batch,
    now: i64,
) -> AppResult<BatchResult> {
    if d.transactions.is_empty() || d.transactions.len() > MAX_BATCH {
        return Err(AppError::Invalid(ErrorCode::BatchSize));
    }
    // All are checked first: deleting a payment takes its interest along, which may be in the list.
    let mut list = vec![];
    for m in &d.transactions {
        let current = find(s, &m.id)?;
        if current.version != m.version {
            return Err(AppError::Conflict(ErrorCode::TransactionChanged));
        }
        list.push((&m.id, current));
    }
    let mut r = BatchResult { applied: 0, skipped: 0 };
    for (id, current) in list {
        let done = apply(s, id, &current, &d.change, now)?;
        if done == Done::Changed {
            s.touch_transaction(id, now)?;
        }
        *(if done == Done::Skipped { &mut r.skipped } else { &mut r.applied }) += 1;
    }
    Ok(r)
}

fn apply(
    s: &(impl TransactionWrites + CategoryReads + ?Sized),
    id: &str,
    current: &Transaction,
    change: &BatchChange,
    now: i64,
) -> AppResult<Done> {
    match change {
        BatchChange::Categorize { category_id } => {
            let category = category_id.as_deref();
            if !takes(s, current, category)? {
                return Ok(Done::Skipped);
            }
            s.categorize(id, category)?;
        }
        BatchChange::Tag { tag } => add_tags(s, id, std::slice::from_ref(tag))?,
        BatchChange::ChangeDate { date } => {
            check_date(*date)?;
            s.move_to_date(id, *date)?;
        }
        BatchChange::Verify { account_id, verified } => {
            s.verify(id, account_id, *verified)?;
            return Ok(Done::Confirmed);
        }
        // The opening balance is corrected, not deleted.
        BatchChange::Delete if current.kind == TransactionKind::Opening => {
            return Ok(Done::Skipped);
        }
        BatchChange::Delete => s.delete_transaction(id, now)?,
    }
    Ok(Done::Changed)
}

/// Whether a transaction can have that category, or none.
fn takes(
    s: &(impl CategoryReads + ?Sized),
    t: &Transaction,
    category: Option<&str>,
) -> AppResult<bool> {
    // A split one has several categories: they are changed by editing it.
    let is_split = t.entries.iter().filter(|p| p.role == EntryRole::Main).count() != 1;
    if is_split || !matches!(t.kind, TransactionKind::Expense | TransactionKind::Income) {
        return Ok(false);
    }
    match category.map(|id| categories::validate(s, id, t.kind)) {
        None | Some(Ok(())) => Ok(true),
        Some(Err(AppError::Invalid(_))) => Ok(false),
        Some(Err(x)) => Err(x),
    }
}

/// Undoes a deletion. Those already active do not change.
pub fn restore(
    s: &(impl TransactionReads + TransactionWrites + ?Sized),
    d: &RestoreInput,
    now: i64,
) -> AppResult<BatchResult> {
    if d.ids.len() > MAX_BATCH {
        return Err(AppError::Invalid(ErrorCode::BatchSize));
    }
    let mut applied = 0;
    for id in &d.ids {
        if s.touches_archived(id)? {
            return Err(AppError::Invalid(ErrorCode::AccountArchived));
        }
        applied += usize::from(s.restore_transaction(id, now)?);
    }
    Ok(BatchResult { applied, skipped: d.ids.len() - applied })
}
