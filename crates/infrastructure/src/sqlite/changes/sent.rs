//! What a copy that goes to the other devices does not need to carry twice.

use super::shared::Shared;
use rusqlite::Connection;

/// In the place of its method: what it asked for is in Drive, and its result is in the copy.
const SENT: &str = "SENT";
/// Those that take up space, such as the files of a transaction. The others stay as they are.
const LIGHT: i64 = 4096;

/// Only for a copy of what is already whole in Drive.
pub fn lighten(c: &Connection) -> rusqlite::Result<()> {
    let sql = "UPDATE changes SET method = ?1, kind = NULL, body = x'' WHERE length(body) > ?2";
    c.execute(sql, rusqlite::params![SENT, LIGHT])?;
    Ok(())
}

pub fn is_sent(s: &Shared) -> bool {
    s.change.method == SENT
}
