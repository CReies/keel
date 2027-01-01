//! A change as the devices give it to each other, and the order in which all of them do it.

use super::{Change, Noted};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use thiserror::Error;

/// The way of writing it. It goes up when an older Keel would understand something else.
const FORMAT: u32 = 1;

/// One of some device, which may be this one.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Shared {
    pub device: String,
    /// Among those of its device.
    pub number: i64,
    pub turn: i64,
    pub change: Change,
}

#[derive(Debug, Error, PartialEq, Eq)]
pub enum Unpacked {
    #[error("it is not a change of Keel or it is damaged")]
    Damaged,
    #[error("it was written by a newer Keel")]
    Newer,
    /// Here it is only known that it was done: whole, it is in Drive.
    #[error("sent")]
    Sent,
}

#[derive(Serialize, Deserialize)]
struct Header {
    format: u32,
    device: String,
    number: i64,
    turn: i64,
    id: String,
    at: i64,
    method: String,
    path: String,
    kind: Option<String>,
    /// So that one that was cut short is not taken for a whole one.
    length: usize,
}

/// What can be read of one from any version.
#[derive(Deserialize)]
struct Format {
    format: u32,
}

impl Shared {
    pub fn of(device: &str, n: Noted) -> Self {
        Self { device: device.into(), number: n.number, turn: n.turn, change: n.change }
    }

    /// A line that says what it is, and after it what the request carried, as it was.
    pub fn pack(&self) -> serde_json::Result<Vec<u8>> {
        let c = &self.change;
        let header = Header {
            format: FORMAT,
            device: self.device.clone(),
            number: self.number,
            turn: self.turn,
            id: c.id.clone(),
            at: c.at,
            method: c.method.clone(),
            path: c.path.clone(),
            kind: c.kind.clone(),
            length: c.body.len(),
        };
        let mut packed = serde_json::to_vec(&header)?;
        packed.push(b'\n');
        packed.extend_from_slice(&c.body);
        Ok(packed)
    }

    pub fn unpack(packed: &[u8]) -> Result<Self, Unpacked> {
        let end = packed.iter().position(|b| *b == b'\n').ok_or(Unpacked::Damaged)?;
        let (line, body) = (&packed[..end], &packed[end + 1..]);
        let format: Format = serde_json::from_slice(line).map_err(|_| Unpacked::Damaged)?;
        if format.format > FORMAT {
            return Err(Unpacked::Newer);
        }
        let h: Header = serde_json::from_slice(line).map_err(|_| Unpacked::Damaged)?;
        if h.length != body.len() {
            return Err(Unpacked::Damaged);
        }
        let body = body.to_vec();
        let change =
            Change { id: h.id, at: h.at, method: h.method, path: h.path, kind: h.kind, body };
        Ok(Self { device: h.device, number: h.number, turn: h.turn, change })
    }
}

/// The same order on every device, no matter how they arrived. One that several did is done once, at its first place.
pub fn in_order(mut all: Vec<Shared>) -> Vec<Shared> {
    all.sort_by(|a, b| (a.turn, &a.device, a.number).cmp(&(b.turn, &b.device, b.number)));
    let mut seen = HashSet::new();
    all.retain(|s| seen.insert(s.change.id.clone()));
    all
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sqlite::changes::AUTOMATIC;

    fn shared(device: &str, number: i64, turn: i64, id: &str) -> Shared {
        let change = Change {
            id: id.into(),
            at: turn - 1,
            method: "POST".into(),
            path: "/api/transactions".into(),
            kind: Some("multipart/form-data; boundary=x".into()),
            body: b"first line\nsecond line\n\x00\xff".to_vec(),
        };
        Shared { device: device.into(), number, turn, change }
    }

    fn ids(all: &[Shared]) -> Vec<&str> {
        all.iter().map(|s| &*s.change.id).collect()
    }

    #[test]
    fn arrives_as_it_was_sent() {
        let one = shared("phone", 3, 50, "a");
        assert_eq!(Shared::unpack(&one.pack().unwrap()), Ok(one));
        let automatic = Change {
            id: "b".into(),
            at: 7,
            method: AUTOMATIC.into(),
            path: "rent/2026-12-01".into(),
            kind: None,
            body: vec![],
        };
        let one = Shared { device: "phone".into(), number: 4, turn: 51, change: automatic };
        assert_eq!(Shared::unpack(&one.pack().unwrap()), Ok(one));
    }

    #[test]
    fn one_that_was_cut_short_is_not_done() {
        let whole = shared("phone", 3, 50, "a").pack().unwrap();
        for end in 0..whole.len() {
            assert_eq!(Shared::unpack(&whole[..end]), Err(Unpacked::Damaged), "{end}");
        }
    }

    #[test]
    fn says_when_this_keel_is_too_old_for_it() {
        let newer = b"{\"format\":2,\"something\":\"else\"}\n";
        assert_eq!(Shared::unpack(newer), Err(Unpacked::Newer));
    }

    #[test]
    fn everyone_puts_them_in_the_same_order() {
        let all = [
            shared("phone", 1, 10, "a"),
            shared("laptop", 1, 10, "b"),
            shared("phone", 2, 11, "c"),
            shared("laptop", 2, 30, "d"),
            shared("phone", 3, 20, "e"),
        ];
        let expected = ["b", "a", "c", "e", "d"];
        assert_eq!(ids(&in_order(all.to_vec())), expected);
        assert_eq!(ids(&in_order(all.iter().rev().cloned().collect())), expected);
    }

    #[test]
    fn what_two_devices_recorded_by_themselves_is_done_once() {
        let all = vec![shared("phone", 1, 20, "same"), shared("laptop", 1, 15, "same")];
        let once = in_order(all);
        assert_eq!(once.iter().map(|s| (&*s.device, s.turn)).collect::<Vec<_>>(), [("laptop", 15)]);
    }
}
