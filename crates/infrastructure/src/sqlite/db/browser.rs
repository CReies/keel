//! Inside the browser: one connection for everything, over the files that it keeps.

use super::{Db, DbError, MIGRATIONS, check, is_system, migrate, prepare};
use crate::error::ApiResult;
use crate::sqlite::changes;
use rusqlite::Connection;
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};

/// The one that writes also reads.
pub(super) struct Readers(Arc<Mutex<Connection>>);

impl Readers {
    pub(super) fn take(&self) -> MutexGuard<'_, Connection> {
        self.0.lock().unwrap_or_else(PoisonError::into_inner)
    }
}

impl Db {
    /// `keep` leaves a copy of the one of another version, before changing it.
    pub fn open(
        name: &str,
        keep: impl Fn(&Connection, usize) -> Result<(), DbError>,
    ) -> Result<Self, DbError> {
        let mut writer = Connection::open(name)?;
        writer.pragma_update(None, "synchronous", "FULL")?;
        prepare(&writer)?;
        migrate(&mut writer, MIGRATIONS, keep)?;
        let writer = Arc::new(Mutex::new(writer));
        Ok(Self { readers: Arc::new(Readers(writer.clone())), writer })
    }

    /// Only in memory, from a copy or as a new installation.
    pub fn in_memory(copy: Option<&[u8]>) -> Result<Self, DbError> {
        let mut c = Connection::open_in_memory()?;
        if let Some(bytes) = copy {
            c.deserialize_read_exact("main", bytes, bytes.len(), false)?;
        }
        prepare(&c)?;
        migrate(&mut c, MIGRATIONS, |_, _| Ok(()))?;
        let writer = Arc::new(Mutex::new(c));
        Ok(Self { readers: Arc::new(Readers(writer.clone())), writer })
    }

    /// Something that is only of the program, out of the finances.
    pub fn with<T>(
        &self,
        f: impl FnOnce(&Connection) -> rusqlite::Result<T>,
    ) -> Result<T, DbError> {
        let mut c = self.writer.lock().unwrap_or_else(PoisonError::into_inner);
        let tx = c.transaction()?;
        let value = f(&tx)?;
        tx.commit()?;
        Ok(value)
    }

    /// The whole database, as it would be in a file.
    pub fn bytes(&self) -> Result<Vec<u8>, DbError> {
        let mut c = self.writer.lock().unwrap_or_else(PoisonError::into_inner);
        Ok(c.serialize("main")?.to_vec())
    }
}

/// The finances of someone from a copy: whole, usable by this program and of no device.
pub fn from_copy(bytes: &[u8]) -> Result<Vec<u8>, DbError> {
    let mut c = Connection::open_in_memory()?;
    let read = c.deserialize_read_exact("main", bytes, bytes.len(), false);
    read.map_err(|_| DbError::Unreadable)?;
    if is_system(&c).map_err(|_| DbError::Unreadable)? {
        return Err(DbError::Unreadable);
    }
    check(&c)?;
    changes::leave_nameless(&c)?;
    Ok(c.serialize("main")?.to_vec())
}

/// A copy for the other devices, without what is already whole in Drive.
pub fn to_share(bytes: &[u8]) -> Result<Vec<u8>, DbError> {
    let mut c = Connection::open_in_memory()?;
    c.deserialize_read_exact("main", bytes, bytes.len(), false)?;
    changes::sent::lighten(&c)?;
    c.execute_batch("VACUUM")?;
    Ok(c.serialize("main")?.to_vec())
}

/// There are no other threads to leave free.
pub(crate) async fn in_thread<T: Send + 'static>(
    f: impl FnOnce() -> ApiResult<T> + Send + 'static,
) -> ApiResult<T> {
    f()
}
