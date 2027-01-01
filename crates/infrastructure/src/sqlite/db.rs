use crate::error::ApiResult;
use rusqlite::{Connection, Transaction, TransactionBehavior};
use std::sync::{Arc, Mutex, PoisonError};
use thiserror::Error;

#[cfg(target_arch = "wasm32")]
mod browser;
#[cfg(not(target_arch = "wasm32"))]
mod server;

#[cfg(target_arch = "wasm32")]
use browser as place;
#[cfg(not(target_arch = "wasm32"))]
use server as place;

#[cfg(target_arch = "wasm32")]
pub use browser::{from_copy, to_share};
pub(crate) use place::in_thread;
#[cfg(not(target_arch = "wasm32"))]
pub use server::copy;

const MIGRATIONS: &[&str] = &[
    include_str!("../../migrations/001_base.sql"),
    include_str!("../../migrations/002_import_and_reconciliation.sql"),
    include_str!("../../migrations/003_cards.sql"),
    include_str!("../../migrations/004_schedules.sql"),
    include_str!("../../migrations/005_investments.sql"),
    include_str!("../../migrations/006_plans.sql"),
    include_str!("../../migrations/007_assistant.sql"),
    include_str!("../../migrations/008_corrections.sql"),
    include_str!("../../migrations/009_devices.sql"),
    include_str!("../../migrations/010_concepts.sql"),
    include_str!("../../migrations/011_files.sql"),
    include_str!("../../migrations/012_milestones.sql"),
    include_str!("../../migrations/013_region.sql"),
    include_str!("../../migrations/014_investment_plugins.sql"),
    include_str!("../../migrations/015_companions.sql"),
    include_str!("../../migrations/016_language.sql"),
];

/// Of the database with the users, which holds no finances.
const SYSTEM_MIGRATIONS: &[&str] = &[
    include_str!("../../migrations/system/001_users.sql"),
    include_str!("../../migrations/system/002_plugins.sql"),
    include_str!("../../migrations/system/003_plugin_keys.sql"),
    include_str!("../../migrations/system/004_local_services.sql"),
    include_str!("../../migrations/system/005_telegram.sql"),
];

pub const FILE: &str = "keel.db";
pub const SYSTEM_FILE: &str = "system.db";

#[derive(Debug, Error)]
pub enum DbError {
    #[error("the database could not be opened: {0}")]
    Sqlite(#[from] rusqlite::Error),
    #[error("the data folder could not be prepared: {0}")]
    File(#[from] std::io::Error),
    #[error("the database is from a newer version ({found}) than this program ({supported})")]
    FutureVersion { found: usize, supported: usize },
    #[error("the file is not a Keel backup or it is damaged")]
    Unreadable,
}

/// A single writer and a few readers. SQLite in WAL mode allows reading while writing.
#[derive(Clone)]
pub struct Db {
    writer: Arc<Mutex<Connection>>,
    readers: Arc<place::Readers>,
}

impl Db {
    pub async fn read<T: Send + 'static>(
        &self,
        f: impl FnOnce(&Connection) -> ApiResult<T> + Send + 'static,
    ) -> ApiResult<T> {
        let readers = self.readers.clone();
        in_thread(move || {
            let c = readers.take();
            // All its queries see the same moment, even if something is written between them.
            let tx = c.unchecked_transaction()?;
            f(&tx)
        })
        .await
    }

    /// Runs everything and discards it: shows what would happen without saving anything.
    pub async fn preview<T: Send + 'static>(
        &self,
        f: impl FnOnce(&Transaction) -> ApiResult<T> + Send + 'static,
    ) -> ApiResult<T> {
        let writer = self.writer.clone();
        in_thread(move || {
            let mut connection = writer.lock().unwrap_or_else(PoisonError::into_inner);
            let tx = connection.transaction_with_behavior(TransactionBehavior::Immediate)?;
            let value = f(&tx)?;
            tx.rollback()?;
            Ok(value)
        })
        .await
    }

    /// Runs everything inside a transaction. An error undoes the whole set.
    pub async fn write<T: Send + 'static>(
        &self,
        f: impl FnOnce(&Transaction) -> ApiResult<T> + Send + 'static,
    ) -> ApiResult<T> {
        let writer = self.writer.clone();
        in_thread(move || {
            let mut connection = writer.lock().unwrap_or_else(PoisonError::into_inner);
            let tx = connection.transaction_with_behavior(TransactionBehavior::Immediate)?;
            #[cfg(target_arch = "wasm32")]
            let before = tx.total_changes();
            let value = f(&tx)?;
            #[cfg(target_arch = "wasm32")]
            super::changes::note(&tx, before)?;
            tx.commit()?;
            Ok(value)
        })
        .await
    }
}

fn prepare(c: &Connection) -> rusqlite::Result<()> {
    c.busy_timeout(std::time::Duration::from_secs(5))?;
    c.pragma_update(None, "foreign_keys", true)?;
    // The container has no temporary folder.
    c.pragma_update(None, "temp_store", "MEMORY")?;
    c.pragma_update(None, "cache_size", -8000)
}

/// Someone's database as a new installation has it, only in memory.
pub fn blank() -> rusqlite::Result<Connection> {
    let c = Connection::open_in_memory()?;
    for sql in MIGRATIONS {
        c.execute_batch(sql)?;
    }
    Ok(c)
}

/// Whether it is the database with the users, and not the finances of someone.
pub fn is_system(c: &Connection) -> Result<bool, DbError> {
    let sql = "SELECT 1 FROM sqlite_schema WHERE type = 'table' AND name = 'users'";
    Ok(c.prepare(sql)?.exists([])?)
}

/// The version of a database, if it is readable, intact and usable by this program.
pub fn check(c: &Connection) -> Result<usize, DbError> {
    let supported = if is_system(c)? { SYSTEM_MIGRATIONS } else { MIGRATIONS }.len();
    let status: String = c.query_row("PRAGMA integrity_check", [], |f| f.get(0))?;
    let version: i64 = c.pragma_query_value(None, "user_version", |f| f.get(0))?;
    let version = usize::try_from(version).unwrap_or(usize::MAX);
    if status != "ok" || version == 0 {
        return Err(DbError::Unreadable);
    }
    if version > supported {
        return Err(DbError::FutureVersion { found: version, supported });
    }
    Ok(version)
}

fn migrate(
    c: &mut Connection,
    migrations: &[&str],
    keep: impl Fn(&Connection, usize) -> Result<(), DbError>,
) -> Result<(), DbError> {
    let current: i64 = c.pragma_query_value(None, "user_version", |f| f.get(0))?;
    let current = usize::try_from(current).unwrap_or(usize::MAX);
    if current > migrations.len() {
        return Err(DbError::FutureVersion { found: current, supported: migrations.len() });
    }
    if current == migrations.len() {
        return Ok(());
    }
    if current > 0 {
        keep(c, current)?;
    }
    for (i, sql) in migrations.iter().enumerate().skip(current) {
        let tx = c.transaction_with_behavior(TransactionBehavior::Immediate)?;
        // Another program may have done it since it was read.
        let done: i64 = tx.pragma_query_value(None, "user_version", |f| f.get(0))?;
        if usize::try_from(done).is_ok_and(|d| d > i) {
            continue;
        }
        tx.execute_batch(sql)?;
        tx.pragma_update(None, "user_version", i64::try_from(i + 1).unwrap_or(i64::MAX))?;
        tx.commit()?;
        tracing::info!(version = i + 1, "migration applied");
    }
    Ok(())
}

#[cfg(test)]
mod tests;
