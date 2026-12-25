use crate::budgets::{BudgetReads, BudgetWrites};
use crate::categories::{CategoryReads, CategoryWrites};
use crate::error::AppResult;
use crate::summary::SummaryReads;

/// The finances of ONE person, already chosen: nothing here says whose they are.
///
/// What runs inside receives the ports and composes with other use cases. It cannot commit nor undo:
/// it only answers `Ok` or `Err`.
pub trait Database: Clone + Send + Sync + 'static {
    /// All that is read is from the same moment, even if something is written in between.
    fn read<T: Send + 'static>(
        &self,
        f: impl FnOnce(&dyn Reading) -> AppResult<T> + Send + 'static,
    ) -> impl Future<Output = AppResult<T>> + Send;

    /// All or nothing: an error undoes the whole set.
    fn write<T: Send + 'static>(
        &self,
        f: impl FnOnce(&dyn Writing) -> AppResult<T> + Send + 'static,
    ) -> impl Future<Output = AppResult<T>> + Send;

    /// The same as `write`, but it is always undone: shows what would happen.
    fn preview<T: Send + 'static>(
        &self,
        f: impl FnOnce(&dyn Writing) -> AppResult<T> + Send + 'static,
    ) -> impl Future<Output = AppResult<T>> + Send;
}

/// Every port that reads. Each use case asks only for the ones it needs.
pub trait Reading: CategoryReads + BudgetReads + SummaryReads {}
impl<S: CategoryReads + BudgetReads + SummaryReads> Reading for S {}

/// Every port, to change something and read it in the same transaction.
pub trait Writing: Reading + CategoryWrites + BudgetWrites {}
impl<S: Reading + CategoryWrites + BudgetWrites> Writing for S {}
