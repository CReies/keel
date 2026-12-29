use crate::accounts::{AccountBalances, AccountReads, AccountWrites};
use crate::budgets::{BudgetReads, BudgetWrites};
use crate::cards::PortfolioReads;
use crate::cards::PortfolioWrites;
use crate::cards::StatementReads;
use crate::cards::StatementWrites;
use crate::cards::{CardReads, CardWrites};
use crate::categories::{CategoryReads, CategoryWrites};
use crate::companions::{CompanionReads, CompanionWrites};
use crate::concepts::ConceptReads;
use crate::concepts::ConceptWrites;
use crate::error::AppResult;
use crate::export::ExportReads;
use crate::goals::GoalReads;
use crate::goals::GoalWrites;
use crate::investments::InvestmentReads;
use crate::investments::InvestmentWrites;
use crate::investments::assets::AssetReads;
use crate::investments::assets::AssetWrites;
use crate::investments::cdts::CdtReads;
use crate::investments::cdts::CdtWrites;
use crate::language::{LanguageReads, LanguageWrites};
use crate::loans::LoanReads;
use crate::loans::LoanWrites;
use crate::look::LookReads;
use crate::look::LookWrites;
use crate::prices::PriceReads;
use crate::prices::PriceWrites;
use crate::reconciliation::ReconciliationReads;
use crate::reconciliation::ReconciliationWrites;
use crate::region::{RegionReads, RegionWrites};
use crate::schedules::ScheduleReads;
use crate::schedules::ScheduleWrites;
use crate::schedules::occurrences::OccurrenceReads;
use crate::schedules::occurrences::OccurrenceWrites;
use crate::summary::SummaryReads;
use crate::transactions::{TransactionReads, TransactionWrites};
use crate::trends::TrendReads;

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
pub trait Reading:
    CategoryReads
    + BudgetReads
    + SummaryReads
    + PriceReads
    + InvestmentReads
    + AssetReads
    + CdtReads
    + ScheduleReads
    + OccurrenceReads
    + PortfolioReads
    + StatementReads
    + LoanReads
    + GoalReads
    + ExportReads
    + TrendReads
    + ReconciliationReads
    + LookReads
    + CompanionReads
    + RegionReads
    + LanguageReads
    + ConceptReads
    + AccountReads
    + AccountBalances
    + CardReads
    + TransactionReads
{
}
impl<
    S: CategoryReads
        + BudgetReads
        + SummaryReads
        + PriceReads
        + InvestmentReads
        + AssetReads
        + CdtReads
        + ScheduleReads
        + OccurrenceReads
        + PortfolioReads
        + StatementReads
        + LoanReads
        + GoalReads
        + ExportReads
        + TrendReads
        + ReconciliationReads
        + LookReads
        + CompanionReads
        + RegionReads
        + LanguageReads
        + ConceptReads
        + AccountReads
        + AccountBalances
        + CardReads
        + TransactionReads,
> Reading for S
{
}

/// Every port, to change something and read it in the same transaction.
pub trait Writing:
    Reading
    + CategoryWrites
    + BudgetWrites
    + PriceWrites
    + InvestmentWrites
    + AssetWrites
    + CdtWrites
    + ScheduleWrites
    + OccurrenceWrites
    + PortfolioWrites
    + StatementWrites
    + LoanWrites
    + GoalWrites
    + ReconciliationWrites
    + LookWrites
    + CompanionWrites
    + RegionWrites
    + LanguageWrites
    + ConceptWrites
    + AccountWrites
    + CardWrites
    + TransactionWrites
{
}
impl<
    S: Reading
        + CategoryWrites
        + BudgetWrites
        + PriceWrites
        + InvestmentWrites
        + AssetWrites
        + CdtWrites
        + ScheduleWrites
        + OccurrenceWrites
        + PortfolioWrites
        + StatementWrites
        + LoanWrites
        + GoalWrites
        + ReconciliationWrites
        + LookWrites
        + CompanionWrites
        + RegionWrites
        + LanguageWrites
        + ConceptWrites
        + AccountWrites
        + CardWrites
        + TransactionWrites,
> Writing for S
{
}
