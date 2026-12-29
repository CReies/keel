use crate::transactions::TransactionInput;
use jiff::civil::Date;
use keel_domain::goals::Share;
use keel_domain::money::Currency;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "goals/")]
pub enum GoalKind {
    Saving,
    /// Some months of expenses.
    Emergency,
}

#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalData {
    pub name: String,
    pub kind: GoalKind,
    pub target: i64,
    /// Of expenses that the target covers. Only for an emergency fund.
    pub months: Option<i64>,
    #[ts(type = "string | null")]
    pub deadline: Option<Date>,
    /// The stops before the target: months in an emergency fund, an amount in any other. Without
    /// them, they stay as they were.
    #[serde(default)]
    pub milestones: Option<Vec<i64>>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct NewGoal {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub currency: Currency,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: GoalData,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalEdit {
    pub version: i64,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: GoalData,
}

#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalShare {
    pub account_id: String,
    pub share: Share,
}

/// Where the money of a goal is. It replaces what there was.
#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalSharesInput {
    pub version: i64,
    pub shares: Vec<GoalShare>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalClosingInput {
    /// If nothing was bought. A purchase has its own.
    #[ts(type = "string")]
    pub date: Date,
    pub purchase: Option<Purchase>,
}

#[derive(Debug, Deserialize, TS)]
#[serde(tag = "source", rename_all = "lowercase")]
#[ts(export, export_to = "goals/")]
pub enum Purchase {
    New {
        transaction: Box<TransactionInput>,
    },
    /// An expense that is already recorded.
    Existing {
        transaction_id: String,
    },
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalPlace {
    pub account_id: String,
    pub share: Share,
    /// What it asks for, and what the account has for it.
    pub wanted: i64,
    pub covered: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalClosing {
    #[ts(type = "string")]
    pub date: Date,
    /// What it had.
    pub amount: i64,
    pub transaction_id: Option<String>,
    /// What the purchase cost.
    pub spent: Option<i64>,
}

/// A stop before the target.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct Milestone {
    /// Of expenses. Only in an emergency fund.
    pub months: Option<i64>,
    pub amount: i64,
    pub reached: bool,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct Goal {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub kind: GoalKind,
    pub currency: Currency,
    pub target: i64,
    pub months: Option<i64>,
    #[ts(type = "string | null")]
    pub deadline: Option<Date>,
    /// From the smallest. The target is not one of them.
    pub milestones: Vec<Milestone>,
    pub places: Vec<GoalPlace>,
    /// What its accounts really have for it.
    pub saved: i64,
    pub missing: i64,
    /// What it asks its accounts for and they do not have.
    pub short: i64,
    /// To arrive on time. Only with a date.
    pub monthly: Option<i64>,
    /// How long an emergency fund lasts with the expenses of late, in tenths of a month.
    pub covers: Option<i64>,
    pub closing: Option<GoalClosing>,
}

/// An account that can hold the money of goals.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalAccount {
    pub account_id: String,
    pub name: String,
    pub currency: Currency,
    /// Zero if it is negative.
    pub value: i64,
    pub assigned: i64,
    /// Without a goal.
    pub free: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalTotal {
    pub currency: Currency,
    pub assigned: i64,
    pub free: i64,
    /// Average of the last complete months. Empty if there are none.
    pub monthly_expenses: Option<i64>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "goals/")]
pub struct GoalList {
    /// In the order in which they take from their accounts.
    pub goals: Vec<Goal>,
    pub closed: Vec<Goal>,
    pub accounts: Vec<GoalAccount>,
    pub totals: Vec<GoalTotal>,
}
