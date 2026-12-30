//! What Keel does, step by step, and what it needs from outside for it.
//!
//! This crate knows nothing about HTTP, SQLite or any service: it asks through its ports.

pub mod accounts;
pub mod assistant;
pub mod budgets;
pub mod cards;
pub mod categories;
pub mod chats;
pub mod companions;
pub mod concepts;
pub mod error;
pub mod export;
pub mod files;
pub mod fingerprint;
pub mod goals;
pub mod ids;
pub mod input;
pub mod language;
pub mod loans;
pub mod look;
pub mod plugins;
pub mod prices;
pub mod reconciliation;
pub mod region;
pub mod summary;
pub mod transactions;
pub mod trends;
mod unit_of_work;
pub mod vault;

pub use unit_of_work::{Database, Reading, Writing};

pub mod investments;

pub mod schedules;

pub mod calendar;

pub mod import;

pub mod session;
pub mod users;
