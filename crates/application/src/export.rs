use crate::error::AppResult;
use crate::transactions::TransactionFilter;

pub struct ExportRow {
    pub date: String,
    pub kind: String,
    pub account: String,
    pub currency: String,
    pub amount: i64,
    pub category: String,
    pub child: String,
    pub description: String,
    pub note: String,
    pub tags: String,
    pub verified: bool,
    pub id: String,
}

pub trait ExportReads {
    /// One row per entry: adding up the rows of an account gives its balance.
    /// With a filter by account, only what touches that account.
    fn export(
        &self,
        filter: &TransactionFilter,
        write: &mut dyn FnMut(ExportRow) -> AppResult<()>,
    ) -> AppResult<()>;
}
