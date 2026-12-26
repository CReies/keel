//! Where the money is, and what is owed.

use crate::error::{AppError, AppResult, ErrorCode};
use keel_domain::transactions as entries;

pub trait AccountReads {
    /// What the transaction rules need, and whether it is archived.
    fn account_for_rules(&self, id: &str) -> AppResult<Option<(entries::Account, bool)>>;
}

/// What the transaction rules need. Rejects archived accounts.
pub fn for_rules(s: &(impl AccountReads + ?Sized), id: &str) -> AppResult<entries::Account> {
    match s.account_for_rules(id)? {
        None => Err(AppError::NotFound(ErrorCode::AccountNotFound)),
        Some((_, true)) => Err(AppError::Invalid(ErrorCode::AccountArchived)),
        Some((account, false)) => Ok(account),
    }
}

mod manage;
pub use manage::*;
#[cfg(test)]
mod tests;
