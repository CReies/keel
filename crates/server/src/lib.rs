//! Keel server: API, web and tasks in a single process.

pub mod accounts;
pub mod backups;
pub mod budgets;
pub mod calendar;
pub mod cards;
pub mod categories;
pub mod clock;
pub mod config;
pub mod db;
pub mod error;
pub mod export;
pub mod goals;
pub mod import;
pub mod investments;
pub mod loans;
pub mod prices;
pub mod reconciliation;
pub mod schedules;
pub mod session;
pub mod summary;
pub mod transactions;
pub mod trends;
pub mod web;

use std::sync::Arc;

#[derive(Clone)]
pub struct AppState {
    pub db: db::Db,
    pub clock: clock::Clock,
    pub login_guard: Arc<session::LoginGuard>,
    pub config: Arc<config::Config>,
    /// Asks for the prices without waiting for the next round.
    pub price_wanted: Arc<tokio::sync::Notify>,
    pub funds: Arc<prices::FundList>,
}

impl AppState {
    pub fn new(config: config::Config, db: db::Db, clock: clock::Clock) -> Self {
        Self {
            db,
            clock,
            login_guard: Arc::default(),
            config: Arc::new(config),
            price_wanted: Arc::default(),
            funds: Arc::default(),
        }
    }
}
