//! What a transaction means for the card it touches.

use crate::error::{AppError, AppResult, ErrorCode};
use crate::transactions::{TransactionInput, TransactionReads};
use keel_domain::cards::CardNature;
pub use keel_domain::cards::book::CardDetail;
use keel_domain::transactions::TransactionKind;
pub trait CardReads {
    fn is_card(&self, account: &str) -> AppResult<bool>;
}

pub trait CardWrites {
    /// In place of what there was.
    fn save_card_detail(&self, transaction: &str, d: &CardDetail) -> AppResult<()>;
}

/// Saves what a transaction typed by the user means for its card.
pub fn save_detail(
    s: &(impl CardReads + CardWrites + TransactionReads + ?Sized),
    d: &TransactionInput,
) -> AppResult<()> {
    let invalid = |code| Err(AppError::Invalid(code));
    let Some(detail) = &d.card else { return Ok(()) };
    let to_card = d.to_account_id.as_deref().map_or(Ok(false), |id| s.is_card(id))?;
    if !s.is_card(&d.account_id)? && !to_card {
        return invalid(ErrorCode::NotACard);
    }
    let fits = match (d.kind, detail.nature) {
        (TransactionKind::Transfer, CardNature::Payment) => to_card,
        (TransactionKind::Transfer, CardNature::Advance) => !to_card,
        (TransactionKind::Transfer, _) => false,
        (TransactionKind::Expense, CardNature::Refund) => d.amount < 0,
        (TransactionKind::Expense, n) => d.amount > 0 && !n.is_credit(),
        (_, n) => n.is_credit() == (d.amount > 0),
    };
    if !fits {
        return invalid(ErrorCode::InvalidData);
    }
    if !(1..=120).contains(&detail.installments) {
        return invalid(ErrorCode::InvalidInstallments);
    }
    if let Some(target) = &detail.target_id
        && (*target == d.id || !s.is_stored(target)?)
    {
        return invalid(ErrorCode::PurchaseNotFound);
    }
    s.save_card_detail(&d.id, detail)
}

mod model;
pub use model::*;
mod portfolio;
pub use portfolio::*;
mod ports;
pub mod statements;
pub use ports::*;
