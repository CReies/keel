use super::proposals::{Change, ProposalStatus, Stored};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::transactions::{
    self, Batch, BatchChange, Recording, Transaction, TransactionInput, TransactionRef,
};
use keel_domain::transactions::TransactionKind;

/// Every operation on a proposal uses the same transaction as the movement and its files.
pub trait Decisions: Recording {
    fn proposal(&self, id: &str, now: i64) -> AppResult<Stored>;
    fn cancel_open(&self, id: &str) -> AppResult<bool>;
    fn save_confirmation(&self, id: &str, data: &TransactionInput) -> AppResult<()>;
    fn save_correction(
        &self,
        id: &str,
        change: &Change,
        data: &TransactionInput,
        before: &TransactionInput,
    ) -> AppResult<Transaction>;
    fn restore_correction(
        &self,
        proposal: &Stored,
        change: &Change,
        before: TransactionInput,
    ) -> AppResult<()>;
}

/// Rewrites the saved transaction with what was proposed and gives what it was before.
pub fn apply(
    c: &impl Decisions,
    k: &Change,
    d: &TransactionInput,
    now: i64,
) -> AppResult<TransactionInput> {
    let (before, _) = transactions::as_input(c, &k.transaction_id)?
        .ok_or(AppError::Conflict(ErrorCode::TransactionChanged))?;
    rewrite(c, k, d, now)?;
    Ok(before)
}

/// The transaction keeps its identifier, which is not that of the proposal.
fn rewrite(c: &impl Decisions, k: &Change, d: &TransactionInput, now: i64) -> AppResult<()> {
    let d = TransactionInput { id: k.transaction_id.clone(), ..d.clone() };
    transactions::change(c, &d, k.version, now)
}

/// Saves the transaction. Confirming twice, from one or from two places, saves it once.
pub fn confirm_one(
    c: &impl Decisions,
    now: i64,
    id: &str,
    edited: Option<TransactionInput>,
) -> AppResult<(Transaction, Option<&'static str>)> {
    let p = c.proposal(id, now)?;
    match p.view.status {
        ProposalStatus::Open => {}
        ProposalStatus::Confirmed => {
            return Ok((transactions::find(c, p.transaction_id())?, None));
        }
        ProposalStatus::Expired => return Err(AppError::Conflict(ErrorCode::ProposalExpired)),
        _ => return Err(AppError::Conflict(ErrorCode::ProposalClosed)),
    }
    let mut d = edited.unwrap_or(p.view.data);
    id.clone_into(&mut d.id);
    let allowed = matches!(
        d.kind,
        TransactionKind::Expense | TransactionKind::Income | TransactionKind::Transfer
    );
    if !allowed {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }
    if let Some(k) = &p.change {
        let before = apply(c, k, &d, now)?;
        return Ok((c.save_correction(id, k, &d, &before)?, Some("correct")));
    }
    transactions::record(c, &d, now)?;
    c.save_confirmation(id, &d)?;
    Ok((transactions::find(c, id)?, Some("confirm")))
}

pub fn cancel(c: &impl Decisions, id: &str, now: i64) -> AppResult<bool> {
    if c.proposal(id, now)?.view.status == ProposalStatus::Confirmed {
        return Err(AppError::Conflict(ErrorCode::ProposalClosed));
    }
    c.cancel_open(id)
}

/// Deletes what was confirmed. It can still be recovered like any other deleted transaction.
/// If it was a correction, the transaction goes back to what it was before.
pub fn undo_one(c: &impl Decisions, id: &str, now: i64) -> AppResult<bool> {
    let p = c.proposal(id, now)?;
    match p.view.status {
        ProposalStatus::Undone => Ok(false),
        ProposalStatus::Confirmed if p.change.is_some() => go_back(c, &p, now),
        ProposalStatus::Confirmed => {
            let version = transactions::find(c, id)?.version;
            let batch = Batch {
                transactions: vec![TransactionRef { id: id.to_owned(), version }],
                change: BatchChange::Delete,
            };
            transactions::apply_batch(c, &batch, now)?;
            Ok(true)
        }
        _ => Err(AppError::Conflict(ErrorCode::ProposalClosed)),
    }
}

fn go_back(c: &impl Decisions, p: &Stored, now: i64) -> AppResult<bool> {
    let (Some(k), Some(before)) = (&p.change, &p.before) else {
        return Err(AppError::Conflict(ErrorCode::ProposalClosed));
    };
    let before: TransactionInput =
        serde_json::from_str(before).map_err(|x| AppError::Internal(x.to_string()))?;
    rewrite(c, k, &before, now)?;

    c.restore_correction(p, k, before)?;
    Ok(true)
}
