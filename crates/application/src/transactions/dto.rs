use crate::cards::CardDetail;
use jiff::civil::Date;
use keel_domain::transactions::{EntryRole, Split, TransactionKind};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Serialize, Deserialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct TransactionInput {
    /// Created by the device. Repeating the request does not duplicate the transaction.
    pub id: String,
    #[ts(type = "string")]
    pub date: Date,
    pub kind: TransactionKind,
    pub account_id: String,
    pub to_account_id: Option<String>,
    /// In cents. A negative expense or income is a refund. In adjustments and opening
    /// balances it carries the sign with which it affects the account.
    pub amount: i64,
    pub to_amount: Option<i64>,
    pub category_id: Option<String>,
    pub description: String,
    pub note: String,
    pub tags: Vec<String>,
    pub charges_gmf: bool,
    /// To split it among several categories. They add up to the amount.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    #[ts(as = "Option<Vec<Split>>", optional)]
    pub splits: Vec<Split>,
    /// When the money of a transfer arrived on another day.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[ts(type = "string", optional)]
    pub to_date: Option<Date>,
    /// Only for what touches a card. When editing, without it nothing changes.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[ts(optional)]
    pub card: Option<CardDetail>,
}

impl TransactionInput {
    /// The required fields. Everything else starts empty.
    pub fn new(
        id: String,
        date: Date,
        kind: TransactionKind,
        account_id: String,
        amount: i64,
    ) -> Self {
        Self {
            id,
            date,
            kind,
            account_id,
            to_account_id: None,
            amount,
            to_amount: None,
            category_id: None,
            description: String::new(),
            note: String::new(),
            tags: vec![],
            charges_gmf: false,
            splits: vec![],
            to_date: None,
            card: None,
        }
    }
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct TransactionEdit {
    pub version: i64,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: TransactionInput,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct Transaction {
    pub id: String,
    pub date: String,
    pub kind: TransactionKind,
    pub description: String,
    pub note: String,
    pub tags: Vec<String>,
    pub version: i64,
    /// The assistant proposed it.
    pub assistant: bool,
    pub entries: Vec<EntryView>,
    pub card: Option<CardDetail>,
    /// The receipt or any other document. They do not change its version.
    pub files: Vec<FileView>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct FileView {
    pub id: String,
    pub name: String,
    /// By its content. Only images and PDF have their own.
    pub mime: String,
    pub size: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct EntryView {
    pub account_id: String,
    pub amount: i64,
    pub role: EntryRole,
    pub category_id: Option<String>,
    /// Only if it differs from the transaction's.
    pub date: Option<String>,
    /// Confirmed by the bank.
    pub verified: bool,
}

#[derive(Debug, Default, Deserialize, TS)]
#[ts(export, export_to = "transactions/", optional_fields)]
pub struct TransactionFilter {
    pub text: Option<String>,
    pub account_id: Option<String>,
    /// Includes its subcategories. `none` finds those without one.
    pub category_id: Option<String>,
    /// Leaves the subcategories out.
    pub direct: Option<bool>,
    pub kind: Option<TransactionKind>,
    #[ts(type = "string", optional)]
    pub from: Option<Date>,
    #[ts(type = "string", optional)]
    pub to: Option<Date>,
    pub tag: Option<String>,
    /// Whether it is confirmed in the filter's account. Requires `account_id`.
    pub verified: Option<bool>,
    pub before: Option<String>,
    pub limit: Option<u32>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct TransactionPage {
    pub transactions: Vec<Transaction>,
    /// Sent as `before` to request the next page.
    pub next: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct TransactionRef {
    pub id: String,
    pub version: i64,
}

#[derive(Debug, Deserialize, TS)]
#[serde(tag = "action", rename_all = "snake_case")]
#[ts(export, export_to = "transactions/")]
pub enum BatchChange {
    Categorize {
        category_id: Option<String>,
    },
    Tag {
        tag: String,
    },
    ChangeDate {
        #[ts(type = "string")]
        date: Date,
    },
    Verify {
        account_id: String,
        verified: bool,
    },
    Delete,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct Batch {
    pub transactions: Vec<TransactionRef>,
    pub change: BatchChange,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct BatchResult {
    pub applied: usize,
    /// Transfers, adjustments or kinds the change does not apply to.
    pub skipped: usize,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct RestoreInput {
    pub ids: Vec<String>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct Suggestions {
    pub account_id: Option<String>,
    /// The most used in the last 90 days, in descending order.
    pub categories: Vec<String>,
    pub descriptions: Vec<UsedDescription>,
    pub tags: Vec<String>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "transactions/")]
pub struct UsedDescription {
    pub description: String,
    pub kind: TransactionKind,
    pub account_id: String,
    pub category_id: Option<String>,
}
