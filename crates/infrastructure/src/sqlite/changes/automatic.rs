//! What Keel records by itself when its date arrives.

use super::{Change, is_shared};
use keel_application::ids;
use rusqlite::Connection;

/// Not a request: Keel recorded an automatic one that arrived.
pub const AUTOMATIC: &str = "AUTOMATIC";

impl Change {
    /// The same one on every device, so it is not recorded twice.
    /// `times`: how many were recorded before for that date, and undone.
    fn automatic_after(schedule: &str, date: &str, at: i64, times: u32) -> Self {
        let path = format!("{schedule}/{date}");
        let mut text = format!("{AUTOMATIC} {path}");
        if times > 0 {
            text = format!("{text} {times}");
        }
        Self { id: ids::of(&text), at, method: AUTOMATIC.into(), path, kind: None, body: vec![] }
    }

    /// Undone, the one from before keeps its name: in the trash, and among what the devices did.
    pub fn automatic(
        c: &Connection,
        schedule: &str,
        date: &str,
        at: i64,
    ) -> rusqlite::Result<Self> {
        let mut times = 0;
        loop {
            let change = Self::automatic_after(schedule, date, at, times);
            if !is_used(c, &change.id)? {
                return Ok(change);
            }
            times += 1;
        }
    }
}

fn is_used(c: &Connection, id: &str) -> rusqlite::Result<bool> {
    let made = "SELECT 1 FROM transactions WHERE id = ?1";
    if c.prepare_cached(made)?.exists([ids::first_of(id)])? {
        return Ok(true);
    }
    Ok(is_shared(c)? && c.prepare_cached("SELECT 1 FROM changes WHERE id = ?1")?.exists([id])?)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sqlite::changes::{doing, follow, note};

    fn blank() -> Connection {
        let c = Connection::open_in_memory().unwrap();
        c.execute_batch("CREATE TABLE transactions (id TEXT PRIMARY KEY)").unwrap();
        c
    }

    fn rent(c: &Connection, date: &str, at: i64) -> Change {
        Change::automatic(c, "rent", date, at).unwrap()
    }

    fn record(c: &Connection, change: &Change) {
        let sql = "INSERT INTO transactions (id) VALUES (?1)";
        c.execute(sql, [ids::first_of(&change.id)]).unwrap();
    }

    #[test]
    fn is_the_same_everywhere() {
        let (phone, laptop) = (blank(), blank());
        let first = rent(&phone, "2026-12-01", 1);
        assert_eq!(first.id, rent(&laptop, "2026-12-01", 2).id);
        assert_ne!(first.id, rent(&phone, "2027-01-01", 1).id);
    }

    #[test]
    fn after_undoing_it_is_another_one_also_the_same_everywhere() {
        let (phone, laptop) = (blank(), blank());
        let first = rent(&phone, "2026-12-01", 1);
        record(&phone, &first);
        record(&laptop, &first);
        let second = rent(&phone, "2026-12-01", 3);
        assert_ne!(first.id, second.id);
        assert_eq!(second.id, rent(&laptop, "2026-12-01", 4).id);
        record(&phone, &second);
        assert_ne!(second.id, rent(&phone, "2026-12-01", 5).id);
    }

    #[test]
    fn what_left_the_trash_is_still_among_the_changes() {
        let c = blank();
        follow(&c, "phone").unwrap();
        let first = rent(&c, "2026-12-01", 1);
        doing(Some(first.clone()));
        let before = c.total_changes();
        record(&c, &first);
        note(&c, before).unwrap();
        doing(None);
        c.execute("DELETE FROM transactions WHERE id IS NOT NULL", []).unwrap();
        assert_ne!(first.id, rent(&c, "2026-12-01", 2).id);
    }
}
