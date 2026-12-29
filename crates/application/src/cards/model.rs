use jiff::civil::Date;
use keel_domain::{
    cards::{Bill, CardRates, CardTerms, MissingRate, book::RealStatement},
    money::{Currency, rate::Rate},
};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardInput {
    /// Zero the first time.
    pub version: i64,
    pub credit_limit: i64,
    pub last4: String,
    pub terms: CardTerms,
    pub rates: CardRates,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardSettings {
    pub version: i64,
    pub credit_limit: i64,
    pub last4: String,
    pub terms: CardTerms,
    pub rates: CardRates,
}

/// A card in the list. The figures are empty until its terms are known.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardSummary {
    pub account_id: String,
    pub name: String,
    pub currency: Currency,
    /// What is owed today, from its transactions. Negative if the balance is in favor.
    pub debt: i64,
    pub status: Option<CardStatus>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardStatus {
    pub last4: String,
    pub credit_limit: i64,
    /// Never below zero.
    pub available: i64,
    /// What is left to pay of the last minimum, and until when.
    pub minimum_pending: i64,
    #[ts(type = "string | null")]
    pub due: Option<Date>,
    pub overdue: bool,
    #[ts(type = "string")]
    pub next_cutoff: Date,
    pub missing_rates: Vec<MissingRate>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardView {
    pub summary: CardSummary,
    pub settings: Option<CardSettings>,
    pub detail: Option<CardProgress>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardProgress {
    /// From the most recent to the oldest.
    pub closed: Vec<CardCutoff>,
    /// The cutoff in progress, if the minimum is paid on time.
    pub next: Bill,
    /// The ones after it, with nothing else bought.
    pub later: Vec<LaterCutoff>,
    pub purchases: Vec<PendingPurchase>,
}

/// A cutoff: what Keel calculates and, if known, what the bank charged.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardCutoff {
    pub bill: Bill,
    pub real: Option<RealStatement>,
    /// Interest and fees charged that no transaction records yet.
    pub unrecorded: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct LaterCutoff {
    #[ts(type = "string")]
    pub cutoff: Date,
    pub minimum: i64,
    pub interest: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct PendingPurchase {
    /// Or the line of the statement, if no transaction records it.
    pub transaction_id: String,
    pub description: String,
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    pub installments: u32,
    /// Those no cutoff has charged yet.
    pub installments_left: u32,
    pub installment: i64,
    /// What it adds to the next cutoff in interest.
    pub interest: i64,
    /// Already charged and not paid yet.
    pub billed: i64,
    /// When the last installment has to be paid.
    #[ts(type = "string | null")]
    pub ends: Option<Date>,
    /// Everything left to pay, billed or not.
    pub pending: i64,
    pub with_interest: bool,
    pub annual_rate: Option<Rate>,
}
