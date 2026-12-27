use crate::error::{ApiError, ApiResult};
use rusqlite::{Connection, OpenFlags, Transaction, TransactionBehavior};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, Mutex, MutexGuard, PoisonError, TryLockError};
use thiserror::Error;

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
];

/// Of the database with the users, which holds no finances.
const SYSTEM_MIGRATIONS: &[&str] = &[include_str!("../../migrations/system/001_users.sql")];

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

/// A screen asks for several things at once. One core is left for the rest of the machine.
const READERS: usize = 3;

/// A single writer and a few readers. SQLite in WAL mode allows reading while writing.
#[derive(Clone)]
pub struct Db {
    writer: Arc<Mutex<Connection>>,
    readers: Arc<Readers>,
}

struct Readers {
    connections: Vec<Mutex<Connection>>,
    turn: AtomicUsize,
}

impl Readers {
    fn open(path: &Path) -> rusqlite::Result<Self> {
        let flags = OpenFlags::SQLITE_OPEN_READ_ONLY | OpenFlags::SQLITE_OPEN_NO_MUTEX;
        let connections = (0..READERS)
            .map(|_| {
                let c = Connection::open_with_flags(path, flags)?;
                prepare(&c)?;
                Ok(Mutex::new(c))
            })
            .collect::<rusqlite::Result<_>>()?;
        Ok(Self { connections, turn: AtomicUsize::new(0) })
    }

    /// The first free one, so that someone alone keeps using the same cache. If all are busy, each
    /// one that arrives waits for a different one.
    fn take(&self) -> MutexGuard<'_, Connection> {
        for connection in &self.connections {
            match connection.try_lock() {
                Ok(free) => return free,
                Err(TryLockError::Poisoned(free)) => return free.into_inner(),
                Err(TryLockError::WouldBlock) => {}
            }
        }
        let next = self.turn.fetch_add(1, Ordering::Relaxed) % self.connections.len();
        self.connections[next].lock().unwrap_or_else(PoisonError::into_inner)
    }
}

impl Db {
    /// The finances of one person.
    pub fn open(folder: &Path, backups: &Path, stamp: i64) -> Result<Self, DbError> {
        Self::open_file(folder, FILE, backups, stamp, MIGRATIONS)
    }

    /// The users and their sessions.
    pub fn open_system(folder: &Path, backups: &Path, stamp: i64) -> Result<Self, DbError> {
        Self::open_file(folder, SYSTEM_FILE, backups, stamp, SYSTEM_MIGRATIONS)
    }

    fn open_file(
        folder: &Path,
        file: &str,
        backups: &Path,
        stamp: i64,
        migrations: &[&str],
    ) -> Result<Self, DbError> {
        std::fs::create_dir_all(folder)?;
        let path = folder.join(file);
        let mut writer = Connection::open(&path)?;
        writer.pragma_update(None, "journal_mode", "WAL")?;
        // FULL: a committed transaction survives a power cut.
        writer.pragma_update(None, "synchronous", "FULL")?;
        prepare(&writer)?;
        migrate(&mut writer, backups, stamp, migrations)?;
        let readers = Arc::new(Readers::open(&path)?);
        Ok(Self { writer: Arc::new(Mutex::new(writer)), readers })
    }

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

    /// Consistent copy of the whole database without stopping the application.
    pub async fn copy(&self, folder: PathBuf, name: String) -> ApiResult<PathBuf> {
        let writer = self.writer.clone();
        in_thread(move || {
            let c = writer.lock().unwrap_or_else(PoisonError::into_inner);
            copy(&c, &folder, &name).map_err(|e| ApiError::Internal(e.to_string()))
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
            let value = f(&tx)?;
            tx.commit()?;
            Ok(value)
        })
        .await
    }
}

pub(crate) async fn in_thread<T: Send + 'static>(
    f: impl FnOnce() -> ApiResult<T> + Send + 'static,
) -> ApiResult<T> {
    tokio::task::spawn_blocking(f).await.map_err(|e| ApiError::Internal(e.to_string()))?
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
    backups: &Path,
    stamp: i64,
    migrations: &[&str],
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
        let name = format!("before-migrate-v{current}-{stamp}");
        let copy = copy(c, backups, &name)?;
        tracing::info!(copy = %copy.display(), "backup taken before migrating");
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

/// Consistent copy even while the database is in use.
pub fn copy(c: &Connection, folder: &Path, name: &str) -> Result<PathBuf, DbError> {
    std::fs::create_dir_all(folder)?;
    let target = folder.join(format!("{name}.db"));
    c.execute("VACUUM INTO ?1", [target.to_string_lossy()])?;
    Ok(target)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::Duration;

    #[test]
    fn migrates_once_and_copies_before_updating() {
        let dir = tempfile::tempdir().unwrap();
        let mut c = Connection::open(dir.path().join("x.db")).unwrap();
        let v1 = "CREATE TABLE a (n INTEGER); INSERT INTO a VALUES (7);";
        migrate(&mut c, dir.path(), 1, &[v1]).unwrap();
        migrate(&mut c, dir.path(), 1, &[v1]).unwrap();
        assert!(!dir.path().join("before-migrate-v1-1.db").exists());

        migrate(&mut c, dir.path(), 2, &[v1, "ALTER TABLE a ADD COLUMN m INTEGER;"]).unwrap();
        assert!(c.prepare("SELECT m FROM a").is_ok());
        let copy = Connection::open(dir.path().join("before-migrate-v1-2.db")).unwrap();
        assert!(copy.prepare("SELECT m FROM a").is_err());
        let n: i64 = copy.query_row("SELECT n FROM a", [], |f| f.get(0)).unwrap();
        assert_eq!(n, 7);
    }

    #[tokio::test]
    async fn a_read_sees_a_single_moment() {
        let dir = tempfile::tempdir().unwrap();
        let db = Db::open(dir.path(), dir.path(), 1).unwrap();
        let other = Connection::open(dir.path().join(FILE)).unwrap();
        let count = |c: &Connection| -> i64 {
            c.query_row("SELECT count(*) FROM settings", [], |f| f.get(0)).unwrap()
        };
        let (before, after) = db
            .read(move |c| {
                let before = count(c);
                other.execute("INSERT INTO settings VALUES ('made up', '1')", [])?;
                Ok((before, count(c)))
            })
            .await
            .unwrap();
        assert_eq!(before, after);
        assert_eq!(db.read(move |c| Ok(count(c))).await.unwrap(), before + 1);
    }

    #[tokio::test]
    async fn a_slow_read_does_not_hold_up_the_next() {
        let dir = tempfile::tempdir().unwrap();
        let db = Db::open(dir.path(), dir.path(), 1).unwrap();
        let (started, running) = tokio::sync::oneshot::channel();
        let (answered, waiting) = std::sync::mpsc::channel();
        let slow = db.read(move |_| {
            let _ = started.send(());
            Ok(waiting.recv_timeout(Duration::from_secs(5)).is_ok())
        });
        // Only once the slow one holds its reader.
        let quick = async {
            running.await.unwrap();
            db.read(move |_| Ok(answered.send(()).is_ok())).await
        };
        let (in_time, _) = tokio::join!(slow, quick);
        assert!(in_time.unwrap());
    }

    #[test]
    fn a_failed_migration_leaves_no_changes() {
        let dir = tempfile::tempdir().unwrap();
        let mut c = Connection::open_in_memory().unwrap();
        assert!(migrate(&mut c, dir.path(), 1, &["CREATE TABLE a (n); BROKEN;"]).is_err());
        let n: i64 = c.query_row("SELECT count(*) FROM sqlite_master", [], |f| f.get(0)).unwrap();
        assert_eq!(n, 0);
    }

    #[test]
    fn does_not_open_a_newer_database() {
        let dir = tempfile::tempdir().unwrap();
        let mut c = Connection::open_in_memory().unwrap();
        c.pragma_update(None, "user_version", 999).unwrap();
        assert!(matches!(
            migrate(&mut c, dir.path(), 1, MIGRATIONS),
            Err(DbError::FutureVersion { found: 999, .. })
        ));
    }
}
