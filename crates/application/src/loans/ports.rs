use super::LoanEdit;
use crate::accounts::AccountBalances;
use crate::error::AppResult;
use crate::transactions::Recording;
use jiff::civil::Date;
use keel_domain::{loans::LoanDirection, money::rate::Rate, transactions::TransactionKind};

pub struct Terms {
    pub direction: LoanDirection,
    pub annual: Option<Rate>,
    pub due: Option<Date>,
    pub installment: Option<i64>,
}

pub struct Existing {
    pub entry: i64,
    pub account: String,
    pub currency: String,
    pub was: String,
    pub category: Option<String>,
    pub amount: i64,
    pub date: Date,
}

pub struct Posting {
    pub id: String,
    pub date: Date,
    pub kind: Option<TransactionKind>,
    pub amount: i64,
    pub account: Option<String>,
    pub interest: i64,
    pub included: bool,
}

pub trait LoanReads {
    fn loan_terms(&self, id: &str) -> AppResult<Option<Terms>>;
    fn loan_direction(&self, account: &str) -> AppResult<Option<LoanDirection>>;
    /// From latest to oldest, including interest shown with a payment.
    fn loan_postings(&self, id: &str) -> AppResult<Vec<Posting>>;
    fn loan_scheduled(&self, id: &str) -> AppResult<bool>;
    fn existing_movement(&self, id: &str, comes_in: bool) -> AppResult<Option<Existing>>;
    fn similar_movement(
        &self,
        account: &str,
        amount: i64,
        from: Date,
        to: Date,
    ) -> AppResult<Option<String>>;
    fn has_payment(&self, tx: &str, id: &str) -> AppResult<bool>;
    fn linked_movements(&self, id: &str) -> AppResult<Vec<String>>;
}

pub trait LoanWrites {
    fn add_loan(&self, id: &str, d: &Terms) -> AppResult<()>;
    fn edit_loan(&self, id: &str, name: &str, d: &LoanEdit) -> AppResult<()>;
    fn set_installment(&self, id: &str, installment: Option<i64>) -> AppResult<()>;
    fn remove_loan(&self, id: &str) -> AppResult<()>;
    fn link_movement(
        &self,
        id: &str,
        loan: &str,
        was: Option<(&str, Option<&str>)>,
    ) -> AppResult<()>;
    fn convert_movement(
        &self,
        id: &str,
        entry: i64,
        sides: [(&str, i64); 2],
        now: i64,
    ) -> AppResult<()>;
    fn detach(&self, loan: &str, id: &str, now: i64) -> AppResult<bool>;
    fn clear_interest(&self, payment: &str) -> AppResult<()>;
    fn link_interest(&self, payment: &str, loan: &str, id: &str) -> AppResult<()>;
    fn forget_payment(&self, tx: &str, now: i64) -> AppResult<()>;
}

pub trait LoanBook: LoanReads + LoanWrites + AccountBalances + Recording {}
impl<S: LoanReads + LoanWrites + AccountBalances + Recording + ?Sized> LoanBook for S {}
