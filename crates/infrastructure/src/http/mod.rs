//! The routes: they turn a request into the call of a use case, and its answer into JSON.

pub mod accounts;
mod body;
pub mod budgets;
pub mod categories;
#[cfg(not(target_arch = "wasm32"))]
pub mod companions;
pub mod concepts;
pub mod export;
pub mod goals;
pub mod language;
pub mod loans;
pub mod look;
#[cfg(not(target_arch = "wasm32"))]
pub mod plugins;
#[cfg(not(target_arch = "wasm32"))]
pub mod prices;
pub mod rates;
pub mod reconciliation;
pub mod region;
pub mod routes;
pub mod summary;
pub mod transactions;
pub mod trends;

pub mod investments;

pub mod schedules;

pub mod calendar;

pub mod cards;

pub use body::JsonBody;
