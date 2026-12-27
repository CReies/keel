use crate::error::AppResult;

/// The purpose ties a key to the service it belongs to.
pub trait Vault {
    fn seal(&self, purpose: &str, text: &str) -> AppResult<String>;
    fn open(&self, purpose: &str, sealed: &str) -> AppResult<Option<String>>;
}
