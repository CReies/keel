use super::{model::Media, proposals::ProposalView};
use crate::{error::ErrorCode, transactions::FileView};
use serde::Serialize;
use serde_json::Value;
use ts_rs::TS;
/// What someone sends, from the web or from Discord.
#[derive(Clone, Default)]
pub struct Incoming {
    /// Of the device. Sending it again does not repeat it.
    pub id: String,
    pub conversation_id: String,
    pub text: String,
    pub photos: Vec<Media>,
    pub voice: Option<Media>,
    /// How long the recording lasts, by the device.
    pub seconds: Option<i64>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct ConversationSummary {
    pub id: String,
    pub title: String,
    pub updated_at: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Conversation {
    pub id: String,
    pub title: String,
    pub messages: Vec<ChatMessage>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum ChatRole {
    User,
    Assistant,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum Attachment {
    Photo,
    Voice,
}

impl Attachment {
    pub fn code(self) -> &'static str {
        match self {
            Self::Photo => "photo",
            Self::Voice => "voice",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum MessageStatus {
    /// The assistant is on it.
    Pending,
    Done,
    Failed,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct ChatMessage {
    pub id: String,
    pub role: ChatRole,
    pub text: String,
    /// What it came with. A recording may bring photos too: then this is the recording, which is not
    /// kept.
    pub attachment: Option<Attachment>,
    /// Its photos. Those of older messages were not kept.
    pub files: Vec<FileView>,
    pub status: MessageStatus,
    /// Why it failed.
    #[ts(as = "Option<ErrorCode>")]
    pub error: Option<Value>,
    pub created_at: i64,
    pub proposals: Vec<ProposalView>,
}
