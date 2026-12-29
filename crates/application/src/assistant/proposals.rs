use crate::transactions::{FileView, TransactionInput};
use serde::Serialize;
use ts_rs::TS;
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "banker/")]
pub enum ProposalStatus {
    Open,
    Confirmed,
    Cancelled,
    /// The user corrected it: there is another one.
    Replaced,
    Expired,
    /// It was confirmed and then deleted.
    Undone,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct ProposalView {
    /// Also of the transaction, once confirmed, unless it corrects one that was already saved.
    pub id: String,
    pub status: ProposalStatus,
    pub data: TransactionInput,
    /// It changes a transaction that was already saved, instead of adding one.
    pub changes_saved: bool,
    /// Only while it is open.
    pub similar: Vec<Similar>,
    /// The photos that go with the transaction when it is confirmed.
    pub files: Vec<FileView>,
}

/// Something that may be the same thing.
#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct Similar {
    pub date: String,
    pub description: String,
    /// Another proposal, still without confirming.
    pub waiting: bool,
}

pub struct Stored {
    pub message_id: String,
    pub number: i64,
    pub view: ProposalView,
    pub change: Option<Change>,
    /// What the transaction was before the change.
    pub before: Option<String>,
}

/// The saved transaction that a proposal corrects.
#[derive(Debug, Clone)]
pub struct Change {
    pub transaction_id: String,
    /// The proposal that recorded it, or that corrected it last.
    pub corrects: String,
    pub version: i64,
}

impl Stored {
    pub fn transaction_id(&self) -> &str {
        self.change.as_ref().map_or(&self.view.id, |k| &k.transaction_id)
    }
}
