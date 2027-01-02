//! The ports of the application over SQLite.

mod accounts;
mod assistant;
mod budgets;
pub mod cards;
mod categories;
pub mod changes;
mod companions;
mod concepts;
pub mod db;
mod export;
mod goals;
pub mod imported;
mod loans;
mod look;
mod plugins;
mod prices;
// Without a Banker nobody makes them.
#[cfg_attr(not(feature = "server"), allow(dead_code))]
pub(crate) mod proposals;
pub use prices::{stored_date, stored_decimal, stored_quote};
mod language;
mod reconciliation;
mod region;
mod summary;
#[cfg(test)]
mod tests;
pub mod transactions;
mod trends;

use crate::error::is_duplicate;
use db::Db;
use keel_application::error::{AppError, AppResult, ErrorCode};
use keel_application::{Database, Reading, Writing};
use keel_domain::money::Currency;
use rusqlite::{Connection, OptionalExtension, Params, Row};

/// An open transaction, seen through the ports.
pub struct Sqlite<'c>(pub &'c Connection);

/// Every query keeps its statement prepared.
impl Sqlite<'_> {
    fn one<T>(
        &self,
        sql: &str,
        params: impl Params,
        read: impl FnOnce(&Row) -> rusqlite::Result<T>,
    ) -> AppResult<Option<T>> {
        let row = self.0.prepare_cached(sql).and_then(|mut s| s.query_row(params, read));
        row.optional().map_err(internal)
    }

    fn many<T>(
        &self,
        sql: &str,
        params: impl Params,
        read: impl FnMut(&Row) -> rusqlite::Result<T>,
    ) -> AppResult<Vec<T>> {
        let rows =
            self.0.prepare_cached(sql).and_then(|mut s| s.query_map(params, read)?.collect());
        rows.map_err(internal)
    }

    fn exists(&self, sql: &str, params: impl Params) -> AppResult<bool> {
        self.0.prepare_cached(sql).and_then(|mut s| s.exists(params)).map_err(internal)
    }

    /// How many rows it changed.
    fn run(&self, sql: &str, params: impl Params) -> AppResult<usize> {
        self.0.prepare_cached(sql).and_then(|mut s| s.execute(params)).map_err(internal)
    }

    /// Fails with `taken` if a UNIQUE constraint does not allow it.
    fn run_unique(&self, sql: &str, params: impl Params, taken: ErrorCode) -> AppResult<()> {
        match self.0.prepare_cached(sql).and_then(|mut s| s.execute(params)) {
            Ok(_) => Ok(()),
            Err(e) if is_duplicate(&e) => Err(AppError::Conflict(taken)),
            Err(e) => Err(internal(e)),
        }
    }
}

fn known_currency(code: &str) -> AppResult<Currency> {
    Currency::from_code(code).ok_or_else(|| AppError::Internal(format!("unknown currency: {code}")))
}

fn internal(e: rusqlite::Error) -> AppError {
    AppError::Internal(e.to_string())
}

/// The transaction is opened and closed by the methods of [`Db`] with the same names.
impl Database for Db {
    async fn read<T: Send + 'static>(
        &self,
        f: impl FnOnce(&dyn Reading) -> AppResult<T> + Send + 'static,
    ) -> AppResult<T> {
        Ok(Db::read(self, move |c| Ok(f(&Sqlite(c))?)).await?)
    }

    async fn write<T: Send + 'static>(
        &self,
        f: impl FnOnce(&dyn Writing) -> AppResult<T> + Send + 'static,
    ) -> AppResult<T> {
        Ok(Db::write(self, move |c| Ok(f(&Sqlite(c))?)).await?)
    }

    async fn preview<T: Send + 'static>(
        &self,
        f: impl FnOnce(&dyn Writing) -> AppResult<T> + Send + 'static,
    ) -> AppResult<T> {
        Ok(Db::preview(self, move |c| Ok(f(&Sqlite(c))?)).await?)
    }
}

mod investments;

mod schedules;
