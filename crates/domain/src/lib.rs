//! Keel's financial rules.
//!
//! This crate knows nothing about the database, HTTP or the clock. Every date is a parameter.

#![cfg_attr(test, allow(clippy::inconsistent_digit_grouping))] // 1_000_00 = one thousand pesos, zero cents

pub mod banks;
pub mod budgets;
pub mod cards;
pub mod goals;
pub mod investments;
pub mod loans;
pub mod money;
pub mod plugins;
pub mod reconciliation;
pub mod schedules;
pub mod statements;
pub mod text;
pub mod transactions;
