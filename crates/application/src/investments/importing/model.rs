//! What is sent to import a statement and what is answered.

use crate::import::{Comparison, RowStatus};
use crate::investments::Place;
use crate::transactions::Transaction;
use jiff::civil::Date;
use keel_domain::investments::statement::{CashRow, InvestmentStatement, StatedOperation};
use keel_domain::money::decimal::Decimal;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// Which asset of Keel is one of the platform.
#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct AssetTarget {
    /// How the platform calls it.
    pub code: String,
    pub asset_id: String,
    /// Creates it if it does not exist.
    #[serde(default)]
    #[ts(optional = nullable)]
    pub name: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct PlatformReading {
    pub file: String,
    /// A new account begins with the cash of the first statement.
    pub place: Place,
    /// All of the same platform, from oldest to newest.
    pub statements: Vec<InvestmentStatement>,
    pub assets: Vec<AssetTarget>,
    /// Positions of the operations that are not imported, counting them all in a row.
    #[serde(default)]
    pub skip_operations: Vec<usize>,
    /// The same, of the rows of the cash.
    #[serde(default)]
    pub skip_cash: Vec<usize>,
    /// Rows of the cash that come in as a new transaction even if they resemble another.
    #[serde(default)]
    pub separate_cash: Vec<usize>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "investments/")]
pub enum OperationStatus {
    New,
    /// Came in with an earlier import.
    AlreadyImported,
    /// It was already recorded by hand.
    Matches,
    /// It sells more than what Keel has: it does not come in.
    MissingUnits,
    Skipped,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct ReadOperation {
    pub operation: StatedOperation,
    pub status: OperationStatus,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct ReadCash {
    pub row: CashRow,
    pub status: RowStatus,
    /// What it ended up as, unless it was skipped.
    pub transaction: Option<Transaction>,
}

/// What the platform says there was of an asset against what Keel gives.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct UnitsComparison {
    pub code: String,
    pub name: String,
    #[ts(type = "string")]
    pub to: Date,
    pub platform: Decimal,
    pub keel: Decimal,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct PlatformResult {
    pub account_id: String,
    /// In the same order as they were sent.
    pub operations: Vec<ReadOperation>,
    pub cash: Vec<ReadCash>,
    /// The last thing known about each asset.
    pub units: Vec<UnitsComparison>,
    /// Of the cash, one per statement that says it.
    pub comparisons: Vec<Comparison>,
}
