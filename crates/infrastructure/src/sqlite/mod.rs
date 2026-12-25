//! The ports of the application over SQLite.

pub mod db;

use db::Db;
use keel_application::error::AppResult;
use keel_application::{Database, Reading, Writing};
use rusqlite::Connection;

/// An open transaction, seen through the ports.
pub struct Sqlite<'c>(pub &'c Connection);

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
