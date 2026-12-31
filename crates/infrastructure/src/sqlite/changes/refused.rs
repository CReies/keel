//! The changes that could not be done after those of another device, until the person chooses.

use super::shared::Shared;
use super::{Change, device};
use crate::{db::Db, error::ApiResult};
use keel_application::ids;
use rusqlite::{Connection, params};
use serde::Serialize;
use serde_json::Value;

/// Not a request: the person already chose what to do with one of them.
pub const CHOSEN: &str = "CHOSEN";

impl Change {
    /// The same one on every device: it does not matter where they choose.
    pub fn chosen(device: &str, number: i64, at: i64) -> Self {
        let path = format!("{device}/{number}");
        let id = ids::of(&format!("{CHOSEN} {path}"));
        Self { id, at, method: CHOSEN.into(), path, kind: None, body: vec![] }
    }
}

/// One of them, as the person has to see it.
#[derive(Debug, Serialize, PartialEq, Eq)]
pub struct Refused {
    pub device: String,
    pub number: i64,
    pub at: i64,
    pub method: String,
    pub path: String,
    /// None if what it carried was a file.
    pub data: Option<Value>,
    /// What Keel answered.
    pub why: Option<Value>,
}

/// Those that wait, in the order in which they were written.
pub fn list(c: &Connection) -> rusqlite::Result<Vec<Refused>> {
    if device(c)?.is_none() {
        return Ok(vec![]);
    }
    let rows = c
        .prepare("SELECT packed, why FROM refused")?
        .query_map([], |f| Ok((f.get(0)?, f.get(1)?)))?
        .collect::<rusqlite::Result<Vec<(Vec<u8>, String)>>>()?;
    let mut all: Vec<(i64, Refused)> = rows
        .into_iter()
        // It was already read once to be able to refuse it.
        .filter_map(|(packed, why)| Some((Shared::unpack(&packed).ok()?, why)))
        .map(|(s, why)| (s.turn, seen(s, &why)))
        .collect();
    all.sort_by(|(a, x), (b, y)| (a, &x.device, x.number).cmp(&(b, &y.device, y.number)));
    Ok(all.into_iter().map(|(_, r)| r).collect())
}

fn seen(s: Shared, why: &str) -> Refused {
    Refused {
        device: s.device,
        number: s.number,
        at: s.change.at,
        method: s.change.method,
        path: s.change.path,
        data: serde_json::from_slice(&s.change.body).ok(),
        why: serde_json::from_str(why).ok(),
    }
}

/// Whoever wrote it no longer has to choose. If another device chose before, nothing happens.
pub async fn forget(db: &Db, device: String, number: i64) -> ApiResult<()> {
    db.write(move |c| {
        let sql = "DELETE FROM refused WHERE device = ?1 AND number = ?2";
        c.execute(sql, params![device, number])?;
        Ok(())
    })
    .await
}

#[cfg(test)]
mod tests {
    use super::super::{again::settle, follow};
    use super::*;
    use crate::sqlite::db::blank;

    fn shared(device: &str, turn: i64, body: &[u8]) -> Shared {
        let (method, path) = ("PUT".into(), "/api/transactions/a".into());
        let change =
            Change { id: device.into(), at: 7, method, path, kind: None, body: body.into() };
        Shared { device: device.into(), number: 1, turn, change }
    }

    #[test]
    fn they_are_seen_in_order_with_their_reason() {
        let c = blank().unwrap();
        assert_eq!(list(&c).unwrap(), []);
        follow(&c, "phone").unwrap();
        settle(&c, &shared("laptop", 30, b"--x\r\nfile"), Some("no json")).unwrap();
        let why = r#"{"code":"transaction_changed"}"#;
        settle(&c, &shared("phone", 20, br#"{"version":1}"#), Some(why)).unwrap();
        let all = list(&c).unwrap();
        assert_eq!(all.iter().map(|r| &*r.device).collect::<Vec<_>>(), ["phone", "laptop"]);
        assert_eq!(all[0].data.as_ref().unwrap()["version"], 1);
        assert_eq!(all[0].why.as_ref().unwrap()["code"], "transaction_changed");
        assert_eq!((&all[1].data, &all[1].why), (&None, &None));
    }

    #[test]
    fn choosing_is_the_same_change_everywhere() {
        let (a, b) = (Change::chosen("phone", 3, 10), Change::chosen("phone", 3, 99));
        assert_eq!(a.id, b.id);
        assert_ne!(a.id, Change::chosen("phone", 4, 10).id);
    }
}
