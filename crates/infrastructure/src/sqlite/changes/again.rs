//! Doing the changes of all the devices again, over a copy that already has some of them.

use super::sent::is_sent;
use super::shared::{Shared, Unpacked, in_order};
use super::{device, follow, keep, noted, prepare, reach};
use rusqlite::{Connection, OptionalExtension, params};

/// What this device has to put back after doing everything again.
pub struct Own {
    name: String,
    wrote: Vec<Shared>,
}

impl Own {
    /// None if this device does not share anything.
    pub fn of(c: &Connection) -> rusqlite::Result<Option<Self>> {
        let Some(name) = device(c)? else { return Ok(None) };
        let wrote = noted(c)?.into_iter().map(|n| Shared::of(&name, n)).collect();
        Ok(Some(Self { name, wrote }))
    }

    pub fn wrote(&self) -> &[Shared] {
        &self.wrote
    }

    /// Leaves its name and what it wrote in the new one.
    pub fn put_back(&self, c: &Connection) -> rusqlite::Result<()> {
        follow(c, &self.name)?;
        for s in &self.wrote {
            keep(
                c,
                &self.name,
                &super::Noted { number: s.number, turn: s.turn, change: s.change.clone() },
            )?;
        }
        Ok(())
    }
}

/// Those that the copy lacks, in the order in which they have to be done.
pub fn missing(
    copy: &Connection,
    own: &Own,
    others: &[Vec<u8>],
) -> rusqlite::Result<Result<Vec<Shared>, Unpacked>> {
    prepare(copy)?;
    let mut all = vec![];
    for packed in others {
        match Shared::unpack(packed) {
            Ok(s) => all.push(s),
            Err(x) => return Ok(Err(x)),
        }
    }
    // After those that came from Drive: of the same one, the one that is whole.
    all.extend(own.wrote.iter().cloned());
    let mut last = copy.prepare("SELECT number FROM reached WHERE device = ?1")?;
    let mut left = vec![];
    for s in in_order(all) {
        let reached: Option<i64> = last.query_row([&s.device], |f| f.get(0)).optional()?;
        if s.number > reached.unwrap_or(0) {
            left.push(s);
        }
    }
    if left.iter().any(is_sent) {
        return Ok(Err(Unpacked::Sent));
    }
    Ok(Ok(left))
}

/// It is already here: done, or kept apart with the reason why it could not be.
pub fn settle(c: &Connection, s: &Shared, why: Option<&str>) -> rusqlite::Result<()> {
    reach(c, &s.device, s.number, s.turn)?;
    if let Some(why) = why {
        let packed = s.pack().map_err(|e| rusqlite::Error::ToSqlConversionFailure(e.into()))?;
        let sql = "INSERT INTO refused (device, number, packed, why) VALUES (?1, ?2, ?3, ?4)
                   ON CONFLICT DO NOTHING";
        c.execute(sql, params![s.device, s.number, packed, why])?;
    }
    Ok(())
}

/// How many are waiting for someone to choose.
pub fn refused(c: &Connection) -> rusqlite::Result<usize> {
    if device(c)?.is_none() {
        return Ok(0);
    }
    c.query_row("SELECT count(*) FROM refused", [], |f| f.get::<_, i64>(0))
        .map(|n| usize::try_from(n).unwrap_or(0))
}

#[cfg(test)]
mod tests {
    use super::super::{Change, doing, note, sent::lighten};
    use super::*;
    use crate::sqlite::db::blank;

    fn write(c: &Connection, id: &str, at: i64) {
        let (method, path) = ("PUT".into(), "/api/look".into());
        doing(Some(Change { id: id.into(), at, method, path, kind: None, body: vec![] }));
        let before = c.total_changes();
        c.execute(
            "INSERT INTO settings (key, value) VALUES (?1, '1') ON CONFLICT DO NOTHING",
            [id],
        )
        .unwrap();
        note(c, before).unwrap();
        doing(None);
    }

    fn device_with(name: &str, changes: &[(&str, i64)]) -> (Connection, Own) {
        let c = blank().unwrap();
        follow(&c, name).unwrap();
        changes.iter().for_each(|(id, at)| write(&c, id, *at));
        let own = Own::of(&c).unwrap().unwrap();
        (c, own)
    }

    fn packed(own: &Own) -> Vec<Vec<u8>> {
        own.wrote().iter().map(|s| s.pack().unwrap()).collect()
    }

    fn ids(all: &[Shared]) -> Vec<&str> {
        all.iter().map(|s| &*s.change.id).collect()
    }

    #[test]
    fn a_copy_only_gets_what_it_lacks() {
        let (_, phone) = device_with("phone", &[("a", 10), ("b", 20)]);
        let (_, laptop) = device_with("laptop", &[("c", 15)]);
        let copy = blank().unwrap();
        let all = missing(&copy, &phone, &packed(&laptop)).unwrap().unwrap();
        assert_eq!(ids(&all), ["a", "c", "b"]);
        settle(&copy, &all[0], None).unwrap();
        settle(&copy, &all[1], Some("conflict")).unwrap();
        assert_eq!(ids(&missing(&copy, &phone, &packed(&laptop)).unwrap().unwrap()), ["b"]);

        // The refused one stays, and is counted by whoever shares.
        phone.put_back(&copy).unwrap();
        assert_eq!(refused(&copy).unwrap(), 1);
    }

    #[test]
    fn it_goes_on_with_its_name_and_its_numbers() {
        let (_, phone) = device_with("phone", &[("a", 10), ("b", 20)]);
        let (_, laptop) = device_with("laptop", &[("c", 5000)]);
        let copy = blank().unwrap();
        for s in missing(&copy, &phone, &packed(&laptop)).unwrap().unwrap() {
            settle(&copy, &s, None).unwrap();
        }
        phone.put_back(&copy).unwrap();
        write(&copy, "d", 30);
        let own = Own::of(&copy).unwrap().unwrap();
        let all: Vec<_> = own.wrote().iter().map(|s| (&*s.change.id, s.number, s.turn)).collect();
        // Written after having seen what the laptop did, it goes after it.
        assert_eq!(all, [("a", 1, 10), ("b", 2, 20), ("d", 3, 5001)]);
    }

    #[test]
    fn one_that_was_already_sent_comes_from_drive_if_the_copy_lacks_it() {
        let (c, whole) = device_with("phone", &[("a", 10), ("b", 20)]);
        c.execute("UPDATE changes SET body = zeroblob(5000) WHERE id = 'b'", []).unwrap();
        let from_drive = packed(&Own::of(&c).unwrap().unwrap());
        lighten(&c).unwrap();
        let light = Own::of(&c).unwrap().unwrap();
        assert!(!is_sent(&light.wrote()[0]) && is_sent(&light.wrote()[1]));

        // With the copy that has it, it is not needed.
        assert_eq!(missing(&c, &light, &[]).unwrap(), Ok(vec![]));
        let copy = blank().unwrap();
        assert_eq!(missing(&copy, &light, &[]).unwrap(), Err(Unpacked::Sent));
        let all = missing(&copy, &light, &from_drive).unwrap().unwrap();
        assert_eq!(ids(&all), ids(whole.wrote()));
        assert_eq!(all[1].change.body.len(), 5000);
    }

    #[test]
    fn one_of_a_newer_keel_stops_everything() {
        let (_, phone) = device_with("phone", &[("a", 10)]);
        let newer = b"{\"format\":99}\n".to_vec();
        let left = missing(&blank().unwrap(), &phone, &[newer]).unwrap();
        assert_eq!(left, Err(Unpacked::Newer));
    }
}
