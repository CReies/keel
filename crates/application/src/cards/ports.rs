use super::{CardDetail, CardInput, CardSettings, statements::StatementInput};
use crate::error::AppResult;
use jiff::civil::Date;
use keel_domain::{
    cards::book::{Movement, Saved},
    statements::{CardLine, CardStatement},
};

pub trait PortfolioReads {
    fn card_settings(&self, id: &str) -> AppResult<Option<CardSettings>>;
    fn card_movements(&self, id: &str) -> AppResult<Vec<Movement>>;
    fn card_statements(&self, id: &str) -> AppResult<Vec<Saved>>;
}

pub trait PortfolioWrites {
    fn replace_card_terms(&self, id: &str, d: &CardInput, import_id: Option<&str>)
    -> AppResult<()>;
}

pub trait StatementReads {
    fn statement_imported(&self, id: &str, cutoff: Date) -> AppResult<Option<bool>>;
    fn imported_charge(&self, key: &str) -> AppResult<Option<String>>;
    fn transaction_exists(&self, id: &str) -> AppResult<bool>;
    fn earlier_purchases(
        &self,
        account_id: &str,
        l: &CardLine,
        from: Date,
        to: Date,
    ) -> AppResult<Vec<String>>;
    fn has_card_detail(&self, id: &str) -> AppResult<bool>;
}

pub trait StatementWrites {
    fn save_statement(&self, id: &str, cutoff: Date, d: &StatementInput) -> AppResult<()>;
    fn remove_statement(&self, id: &str, cutoff: Date) -> AppResult<()>;
    fn import_statement(
        &self,
        account_id: &str,
        s: &CardStatement,
        import_id: &str,
    ) -> AppResult<()>;
    fn import_line(
        &self,
        account_id: &str,
        cutoff: Date,
        i: i64,
        transaction: Option<&str>,
        line: &CardLine,
    ) -> AppResult<()>;
    fn import_card_detail(&self, id: &str, detail: &CardDetail, import_id: &str) -> AppResult<()>;
    fn revert_card_import(&self, import_id: &str) -> AppResult<()>;
}
