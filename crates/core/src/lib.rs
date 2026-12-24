//! Keel's financial rules.
//!
//! This crate knows nothing about the database, HTTP or the clock. Every date is a parameter.

#![cfg_attr(test, allow(clippy::inconsistent_digit_grouping))] // 1_000_00 = one thousand pesos, zero cents

pub mod bank;
pub mod budget;
pub mod card;
pub mod cdt;
pub mod decimal;
pub mod gmf;
pub mod goal;
pub mod holding;
pub mod loan;
pub mod money;
pub mod rate;
pub mod reconciliation;
pub mod schedule;
pub mod text;
pub mod transaction;
