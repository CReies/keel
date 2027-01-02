//! Keel server: API, web and tasks in a single process.
//! Without `server` there is only what a device does by itself, in the browser or in the phone: the finances of one person.

#[cfg(feature = "server")]
pub mod assistant;
#[cfg_attr(not(feature = "server"), path = "backups/browser.rs")]
pub mod backups;
#[cfg(feature = "server")]
pub mod chats;
pub mod clock;
#[cfg(feature = "server")]
pub mod config;
#[cfg(feature = "server")]
pub mod discord;
pub mod error;
pub mod files;
pub mod http;
#[cfg(feature = "server")]
pub mod hub;
pub mod import;

#[cfg(feature = "server")]
mod outgoing;
#[cfg_attr(not(feature = "server"), path = "plugins/browser.rs")]
pub mod plugins;
#[cfg(feature = "server")]
pub mod prices;
pub use http::schedules;
#[cfg(feature = "server")]
pub mod secrets;
#[cfg(feature = "server")]
pub mod session;
pub mod sqlite;
pub mod start_over;
#[cfg(feature = "server")]
pub mod telegram;
#[cfg(feature = "server")]
pub mod users;
#[cfg(feature = "server")]
pub mod web;

#[cfg(feature = "server")]
pub use hub::Hub;
pub use sqlite::db;

use axum::{extract::FromRequestParts, http::request::Parts};
use keel_application::Database;
#[cfg(feature = "server")]
use std::path::PathBuf;
use std::sync::Arc;

/// Keeps those bytes as the copy from before.
#[cfg(not(feature = "server"))]
pub type Keep = Arc<dyn Fn(&[u8]) -> Result<(), String> + Send + Sync>;

/// What one person can reach. Its database only has the finances of that person, so no query has
/// to remember whose they are.
#[derive(Clone)]
pub struct AppState {
    pub user: Arc<str>,
    pub db: db::Db,
    #[cfg(feature = "server")]
    pub backups: PathBuf,
    #[cfg(feature = "server")]
    pub secrets: secrets::Secrets,
    pub clock: clock::Clock,
    #[cfg(feature = "server")]
    pub config: Arc<config::Config>,
    /// Asks for the prices without waiting for the next round.
    pub price_wanted: Arc<tokio::sync::Notify>,
    #[cfg(feature = "server")]
    pub funds: Arc<prices::FundList>,
    pub shelf: plugins::Shelf,
    /// Keeps a copy of everything before a big change.
    #[cfg(not(feature = "server"))]
    pub keep: Keep,
    #[cfg(feature = "server")]
    pub services: assistant::Services,
}

impl AppState {
    /// What the use cases can reach of this person.
    pub fn finances(&self) -> impl Database {
        self.db.clone()
    }
}

/// Only [`session::require`] puts it in the request: a route without a session has no database.
impl<S: Sync> FromRequestParts<S> for AppState {
    type Rejection = error::ApiError;

    async fn from_request_parts(parts: &mut Parts, _: &S) -> Result<Self, Self::Rejection> {
        parts.extensions.get::<Self>().cloned().ok_or(error::ApiError::NoSession)
    }
}
