//! What this device wrote, to do it again on the others. Each change is noted in the same transaction as what it
//! wrote: there is never one without the other.

use keel_application::ids;
use rusqlite::{Connection, OptionalExtension, params};
use std::cell::RefCell;

pub mod shared;
#[cfg(test)]
mod tests;

/// They are not in the migrations: whoever does not share anything lacks them.
pub const TABLES: &[&str] = &["changes", "device"];

/// A request that wrote something.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Change {
    pub id: String,
    /// When it was done, in milliseconds: also what Keel understood by today.
    pub at: i64,
    pub method: String,
    pub path: String,
    pub kind: Option<String>,
    pub body: Vec<u8>,
}

/// One that is waiting to reach the others.
#[derive(Debug, PartialEq, Eq)]
pub struct Noted {
    pub number: i64,
    /// Its place among those of all the devices. Unlike the time, it never goes back.
    pub turn: i64,
    pub change: Change,
}

/// Not a request: Keel recorded an automatic one that arrived.
pub const AUTOMATIC: &str = "AUTOMATIC";

impl Change {
    /// The same one on every device, so it is not recorded twice.
    pub fn automatic(schedule: &str, date: &str, at: i64) -> Self {
        let path = format!("{schedule}/{date}");
        let id = ids::of(&format!("{AUTOMATIC} {path}"));
        Self { id, at, method: AUTOMATIC.into(), path, kind: None, body: vec![] }
    }
}

thread_local! {
    static DOING: RefCell<Option<Change>> = const { RefCell::new(None) };
}

/// From here on, what is written is because of that change.
pub fn doing(change: Option<Change>) {
    ids::come_from(change.as_ref().map(|c| c.id.clone()));
    DOING.set(change);
}

/// The time of the change that is being done.
pub fn moment() -> Option<i64> {
    DOING.with_borrow(|c| c.as_ref().map(|c| c.at))
}

fn is_shared(c: &Connection) -> rusqlite::Result<bool> {
    let sql = "SELECT 1 FROM sqlite_schema WHERE type = 'table' AND name = 'device'";
    c.prepare_cached(sql)?.exists([])
}

/// The name of this device among the others, if it shares its changes: the last one that it was given.
pub fn device(c: &Connection) -> rusqlite::Result<Option<String>> {
    if !is_shared(c)? {
        return Ok(None);
    }
    let sql = "SELECT id FROM device ORDER BY number DESC LIMIT 1";
    let name = c.prepare_cached(sql)?.query_row([], |f| f.get(0)).optional()?;
    Ok(name.flatten())
}

/// Starts noting what is written, with a name that nobody else has.
pub fn follow(c: &Connection, name: &str) -> rusqlite::Result<()> {
    c.execute_batch(
        "CREATE TABLE IF NOT EXISTS device (
             number INTEGER PRIMARY KEY AUTOINCREMENT,
             id TEXT UNIQUE
         ) STRICT;
         CREATE TABLE IF NOT EXISTS changes (
             number INTEGER PRIMARY KEY AUTOINCREMENT,
             device TEXT NOT NULL,
             id TEXT NOT NULL,
             turn INTEGER NOT NULL,
             at INTEGER NOT NULL,
             method TEXT NOT NULL,
             path TEXT NOT NULL,
             kind TEXT,
             body BLOB NOT NULL,
             UNIQUE (device, id)
         ) STRICT;",
    )?;
    c.execute("INSERT INTO device (id) VALUES (?1)", [name])?;
    Ok(())
}

/// A copy that goes to another place is of no device: two with the same name would mix their changes up.
pub fn leave_nameless(c: &Connection) -> rusqlite::Result<()> {
    if device(c)?.is_some() {
        c.execute("INSERT INTO device (id) VALUES (NULL)", [])?;
    }
    Ok(())
}

/// Notes the change that is being done, if something was written since `before`.
pub fn note(c: &Connection, before: u64) -> rusqlite::Result<()> {
    let Some(d) = DOING.with_borrow(Clone::clone) else { return Ok(()) };
    if c.total_changes() == before {
        return Ok(());
    }
    let Some(device) = device(c)? else { return Ok(()) };
    c.prepare_cached(
        "INSERT INTO changes (device, id, turn, at, method, path, kind, body)
         VALUES (?1, ?2, max(?3, coalesce((SELECT max(turn) FROM changes), 0) + 1),
                 ?3, ?4, ?5, ?6, ?7)
         ON CONFLICT (device, id) DO NOTHING",
    )?
    .execute(params![device, d.id, d.at, d.method, d.path, d.kind, d.body])?;
    Ok(())
}

/// What this device wrote, in order.
pub fn noted(c: &Connection) -> rusqlite::Result<Vec<Noted>> {
    let Some(device) = device(c)? else { return Ok(vec![]) };
    let sql = "SELECT number, turn, id, at, method, path, kind, body FROM changes
               WHERE device = ?1 ORDER BY number";
    c.prepare_cached(sql)?
        .query_map([device], |f| {
            let change = Change {
                id: f.get(2)?,
                at: f.get(3)?,
                method: f.get(4)?,
                path: f.get(5)?,
                kind: f.get(6)?,
                body: f.get(7)?,
            };
            Ok(Noted { number: f.get(0)?, turn: f.get(1)?, change })
        })?
        .collect()
}
