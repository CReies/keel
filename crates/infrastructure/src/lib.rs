//! Keel server: API, web and tasks in a single process.

pub mod accounts;
pub mod assistant;
pub mod backups;
pub mod budgets;
pub mod calendar;
pub mod cards;
pub mod clock;
pub mod concepts;
pub mod config;
pub mod discord;
pub mod error;
pub mod export;
pub mod files;
pub mod goals;
pub mod http;
pub mod hub;
pub mod import;
pub mod investments;
pub mod loans;
pub mod look;
mod outgoing;
pub mod prices;
pub mod reconciliation;
pub mod schedules;
pub mod secrets;
pub mod session;
pub mod sqlite;
pub mod start_over;
pub mod summary;
pub mod transactions;
pub mod trends;
pub mod users;
pub mod web;

pub use hub::Hub;
pub use sqlite::db;

use axum::{extract::FromRequestParts, http::request::Parts};
use keel_application::Database;
use std::path::PathBuf;
use std::sync::Arc;

/// What one person can reach. Its database only has the finances of that person, so no query has
/// to remember whose they are.
#[derive(Clone)]
pub struct AppState {
    pub user: Arc<str>,
    pub db: db::Db,
    pub backups: PathBuf,
    pub secrets: secrets::Secrets,
    pub clock: clock::Clock,
    pub config: Arc<config::Config>,
    /// Asks for the prices without waiting for the next round.
    pub price_wanted: Arc<tokio::sync::Notify>,
    pub funds: Arc<prices::FundList>,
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
