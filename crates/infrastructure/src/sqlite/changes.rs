//! What this device wrote, to do it again on the others. Each change is noted in the same transaction as what it
//! wrote: there is never one without the other.

use keel_application::ids;
use rusqlite::{Connection, OptionalExtension, params};
use std::cell::RefCell;

pub mod again;
pub mod refused;
pub mod same;
pub mod shared;
#[cfg(test)]
mod tests;

/// They are not in the migrations: whoever does not share anything lacks them.
pub const TABLES: &[&str] = &["changes", "device", "reached", "refused", "same"];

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

fn prepare(c: &Connection) -> rusqlite::Result<()> {
    c.execute_batch(
        "CREATE TABLE IF NOT EXISTS device (
             number INTEGER PRIMARY KEY AUTOINCREMENT,
             id TEXT
         ) STRICT;
         CREATE TABLE IF NOT EXISTS changes (
             device TEXT NOT NULL,
             number INTEGER NOT NULL,
             id TEXT NOT NULL,
             turn INTEGER NOT NULL,
             at INTEGER NOT NULL,
             method TEXT NOT NULL,
             path TEXT NOT NULL,
             kind TEXT,
             body BLOB NOT NULL,
             PRIMARY KEY (device, number),
             UNIQUE (device, id)
         ) STRICT;
         -- The last one of each device that is already here.
         CREATE TABLE IF NOT EXISTS reached (
             device TEXT PRIMARY KEY,
             number INTEGER NOT NULL,
             turn INTEGER NOT NULL
         ) STRICT;
         -- Those that could not be done, until someone chooses.
         CREATE TABLE IF NOT EXISTS refused (
             device TEXT NOT NULL,
             number INTEGER NOT NULL,
             packed BLOB NOT NULL,
             why TEXT NOT NULL,
             PRIMARY KEY (device, number)
         ) STRICT;
         -- What two devices made twice, and the one that stayed.
         CREATE TABLE IF NOT EXISTS same (
             gone TEXT PRIMARY KEY,
             stays TEXT NOT NULL
         ) STRICT;",
    )
}

/// Starts noting what is written, with a name that nobody else has.
pub fn follow(c: &Connection, name: &str) -> rusqlite::Result<()> {
    prepare(c)?;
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
    let sql = "SELECT 1 FROM changes WHERE device = ?1 AND id = ?2";
    if c.prepare_cached(sql)?.exists([&device, &d.id])? {
        return Ok(());
    }
    let last = "SELECT coalesce(max(turn), 0),
                       coalesce(max(number) FILTER (WHERE device = ?1), 0) FROM reached";
    let (turn, number): (i64, i64) =
        c.prepare_cached(last)?.query_row([&device], |f| Ok((f.get(0)?, f.get(1)?)))?;
    let noted = Noted { number: number + 1, turn: d.at.max(turn + 1), change: d };
    reach(c, &device, noted.number, noted.turn)?;
    keep(c, &device, &noted)
}

/// From now on that one of that device is here, and those before it.
fn reach(c: &Connection, device: &str, number: i64, turn: i64) -> rusqlite::Result<()> {
    let sql = "INSERT INTO reached (device, number, turn) VALUES (?1, ?2, ?3)
               ON CONFLICT (device) DO UPDATE
               SET number = max(number, excluded.number), turn = max(turn, excluded.turn)";
    c.prepare_cached(sql)?.execute(params![device, number, turn])?;
    Ok(())
}

fn keep(c: &Connection, device: &str, n: &Noted) -> rusqlite::Result<()> {
    let sql = "INSERT INTO changes (device, number, id, turn, at, method, path, kind, body)
               VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9) ON CONFLICT DO NOTHING";
    let d = &n.change;
    c.prepare_cached(sql)?
        .execute(params![device, n.number, d.id, n.turn, d.at, d.method, d.path, d.kind, d.body])?;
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
