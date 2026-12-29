//! The price of an asset that a plugin knows how to ask for.

use crate::error::{AppError, AppResult, ErrorCode};
use keel_domain::plugins::{is_id, prices::is_code};
use serde::{Deserialize, Deserializer, Serialize};
use ts_rs::TS;

/// Who is asked and by which code.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct AssetQuote {
    pub plugin: String,
    pub code: String,
}

impl AssetQuote {
    pub fn check(&self) -> AppResult<()> {
        if is_id(&self.plugin) && is_code(&self.code) {
            Ok(())
        } else {
            Err(AppError::Invalid(ErrorCode::InvalidData))
        }
    }
}

/// Tells apart what was not sent, which stays as it was, from what was sent empty.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub enum SentQuote {
    #[default]
    Missing,
    Sent(Option<AssetQuote>),
}

impl<'de> Deserialize<'de> for SentQuote {
    fn deserialize<D: Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        Option::deserialize(d).map(Self::Sent)
    }
}
