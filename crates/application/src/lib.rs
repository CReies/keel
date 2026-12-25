//! What Keel does, step by step, and what it needs from outside for it.
//!
//! This crate knows nothing about HTTP, SQLite or any service: it asks through its ports.

pub mod budgets;
pub mod categories;
pub mod error;
pub mod input;
pub mod summary;
mod unit_of_work;

pub use unit_of_work::{Database, Reading, Writing};
