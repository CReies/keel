//! On a server: its files, and several threads.

use super::{Db, DbError, FILE, MIGRATIONS, SYSTEM_FILE, SYSTEM_MIGRATIONS, migrate, prepare};
use crate::error::{ApiError, ApiResult};
use rusqlite::{Connection, OpenFlags};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, Mutex, MutexGuard, PoisonError, TryLockError};

/// A screen asks for several things at once. One core is left for the rest of the machine.
const READERS: usize = 3;

pub(super) struct Readers {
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
    pub(super) fn take(&self) -> MutexGuard<'_, Connection> {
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
        migrate_files(&mut writer, backups, stamp, migrations)?;
        let readers = Arc::new(Readers::open(&path)?);
        Ok(Self { writer: Arc::new(Mutex::new(writer)), readers })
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
}

pub(crate) async fn in_thread<T: Send + 'static>(
    f: impl FnOnce() -> ApiResult<T> + Send + 'static,
) -> ApiResult<T> {
    tokio::task::spawn_blocking(f).await.map_err(|e| ApiError::Internal(e.to_string()))?
}

/// Consistent copy even while the database is in use.
pub fn copy(c: &Connection, folder: &Path, name: &str) -> Result<PathBuf, DbError> {
    std::fs::create_dir_all(folder)?;
    let target = folder.join(format!("{name}.db"));
    c.execute("VACUUM INTO ?1", [target.to_string_lossy()])?;
    Ok(target)
}

/// Before changing a database of another version, it leaves a copy among the backups.
pub(super) fn migrate_files(
    c: &mut Connection,
    backups: &Path,
    stamp: i64,
    migrations: &[&str],
) -> Result<(), DbError> {
    migrate(c, migrations, |c, version| {
        let copy = copy(c, backups, &format!("before-migrate-v{version}-{stamp}"))?;
        tracing::info!(copy = %copy.display(), "backup taken before migrating");
        Ok(())
    })
}
