use jiff::civil::Date;
use keel_domain::loans::LoanDirection;
use keel_domain::money::{Currency, rate::Rate};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// Which movement of the bank it is.
#[derive(Debug, Deserialize, TS)]
#[serde(tag = "source", rename_all = "lowercase")]
#[ts(export, export_to = "loans/")]
pub enum LoanMoney {
    New {
        /// Created by the device. Repeating the request does not move the money twice.
        transaction_id: String,
        account_id: String,
        charges_gmf: bool,
        /// There is another one alike and it is not the same.
        #[serde(default)]
        repeated: bool,
    },
    /// An expense or income that is already recorded: it becomes a transfer with the loan.
    Existing { transaction_id: String },
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "loans/")]
pub struct NewLoan {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub name: String,
    pub direction: LoanDirection,
    pub currency: Currency,
    /// What is owed on that date. With an existing movement, they are those of the movement.
    pub amount: i64,
    #[ts(type = "string")]
    pub date: Date,
    pub annual: Option<Rate>,
    #[ts(type = "string | null")]
    pub due: Option<Date>,
    /// What is paid each month, with its interest.
    #[serde(default)]
    pub installment: Option<i64>,
    /// Empty if the money moved before what Keel knows.
    pub money: Option<LoanMoney>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "loans/")]
pub struct LoanEdit {
    pub version: i64,
    pub name: String,
    pub annual: Option<Rate>,
    #[ts(type = "string | null")]
    pub due: Option<Date>,
    /// Zero removes it. Without it, it stays as it was.
    #[serde(default)]
    pub installment: Option<i64>,
    pub archived: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "loans/")]
pub enum LoanMovementKind {
    /// The money that was lent.
    Disbursement,
    Payment,
    /// Interest or charges on their own.
    Interest,
    Adjustment,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "loans/")]
pub struct LoanMovement {
    pub transaction_id: String,
    #[ts(type = "string")]
    pub date: Date,
    pub kind: LoanMovementKind,
    /// Positive, except for an adjustment that lowers what is owed.
    pub amount: i64,
    /// The part of a payment that is interest.
    pub interest: i64,
    /// Where the money went to or came from.
    pub account_id: Option<String>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "loans/")]
pub struct Loan {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub direction: LoanDirection,
    pub currency: Currency,
    pub archived: bool,
    pub annual: Option<Rate>,
    #[ts(type = "string | null")]
    pub due: Option<Date>,
    /// What is left. Negative if more was paid.
    pub owed: i64,
    /// Payments without their interest.
    pub repaid: i64,
    pub interest: i64,
    /// What the interest since the last payment would be. Only with a rate.
    pub suggested_interest: Option<i64>,
    /// What is paid each month: the one the user wrote or, without it, the usual payment.
    pub installment: Option<i64>,
    /// Nobody wrote it: it comes from the payments.
    pub installment_guessed: bool,
    /// Empty without an installment, or if it does not cover the interest.
    pub installments_left: Option<u32>,
    /// From the most recent to the oldest.
    pub movements: Vec<LoanMovement>,
    /// Only what was recorded when it was created: it can be deleted.
    pub untouched: bool,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "loans/")]
pub struct LoanPaymentInput {
    pub money: LoanMoney,
    /// Everything that was paid. With an existing movement, they are those of the movement.
    pub amount: i64,
    #[ts(type = "string")]
    pub date: Date,
    /// The part that is interest, and the identifier of its transaction.
    pub interest: i64,
    pub interest_id: String,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "loans/")]
pub struct LoanInterestInput {
    /// Zero takes it away.
    pub interest: i64,
    pub interest_id: String,
}
