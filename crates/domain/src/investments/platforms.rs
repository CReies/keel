//! What a plugin says about the places where investments are kept.

use crate::money::Currency;
use crate::statements::Product;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "investments/")]
pub enum AssetKind {
    Fund,
    Stock,
}

impl AssetKind {
    pub fn code(self) -> &'static str {
        match self {
            Self::Fund => "fund",
            Self::Stock => "stock",
        }
    }
}

/// Each one keeps its cash in a single currency. One with two is two platforms.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Platform {
    /// It links an account with its statements, so it never changes.
    pub code: Product,
    /// The one of the account that is created for it.
    pub name: String,
    pub currency: Currency,
}

/// Every platform that the installed plugins know.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Platforms(pub Vec<Platform>);

impl Platforms {
    pub fn get(&self, code: &Product) -> Option<&Platform> {
        self.0.iter().find(|p| p.code == *code)
    }
}
