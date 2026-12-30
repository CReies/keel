//! Keel server: API, web and tasks in a single process.
//! Inside the browser there is only what works without a server: the finances of one person.

#[cfg(not(target_arch = "wasm32"))]
pub mod assistant;
#[cfg_attr(target_arch = "wasm32", path = "backups/browser.rs")]
pub mod backups;
#[cfg(not(target_arch = "wasm32"))]
pub mod chats;
pub mod clock;
#[cfg(not(target_arch = "wasm32"))]
pub mod config;
#[cfg(not(target_arch = "wasm32"))]
pub mod discord;
pub mod error;
pub mod files;
pub mod http;
#[cfg(not(target_arch = "wasm32"))]
pub mod hub;
pub mod import;

#[cfg(not(target_arch = "wasm32"))]
mod outgoing;
#[cfg_attr(target_arch = "wasm32", path = "plugins/browser.rs")]
pub mod plugins;
#[cfg(not(target_arch = "wasm32"))]
pub mod prices;
pub use http::schedules;
#[cfg(not(target_arch = "wasm32"))]
pub mod secrets;
#[cfg(not(target_arch = "wasm32"))]
pub mod session;
pub mod sqlite;
pub mod start_over;
#[cfg(not(target_arch = "wasm32"))]
pub mod telegram;
#[cfg(not(target_arch = "wasm32"))]
pub mod users;
#[cfg(not(target_arch = "wasm32"))]
pub mod web;

#[cfg(not(target_arch = "wasm32"))]
pub use hub::Hub;
pub use sqlite::db;

use axum::{extract::FromRequestParts, http::request::Parts};
use keel_application::Database;
#[cfg(not(target_arch = "wasm32"))]
use std::path::PathBuf;
use std::sync::Arc;

/// What one person can reach. Its database only has the finances of that person, so no query has
/// to remember whose they are.
#[derive(Clone)]
pub struct AppState {
    pub user: Arc<str>,
    pub db: db::Db,
    #[cfg(not(target_arch = "wasm32"))]
    pub backups: PathBuf,
    #[cfg(not(target_arch = "wasm32"))]
    pub secrets: secrets::Secrets,
    pub clock: clock::Clock,
    #[cfg(not(target_arch = "wasm32"))]
    pub config: Arc<config::Config>,
    /// Asks for the prices without waiting for the next round.
    pub price_wanted: Arc<tokio::sync::Notify>,
    #[cfg(not(target_arch = "wasm32"))]
    pub funds: Arc<prices::FundList>,
    pub shelf: plugins::Shelf,
    /// Keeps a copy of everything before a big change.
    #[cfg(target_arch = "wasm32")]
    pub keep: fn(&[u8]) -> Result<(), String>,
    #[cfg(not(target_arch = "wasm32"))]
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
