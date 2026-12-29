//! How each person wants Keel to look, the same on all their devices. The values of the themes are in
//! the web and in the app: here is only what was chosen, piece by piece, so that changing one on a
//! phone does not lose what was changed in another one on the computer.

use crate::error::{AppError, AppResult, ErrorCode};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use ts_rs::TS;

const MAX_PIECES: usize = 100;
const MAX_KEY: usize = 40;
const MAX_NAME: usize = 40;
/// Its `theme` is who keeps the Banker company, and its `name` how they call it.
const BANKER: &str = "banker";
const DAY: i64 = 24 * 3600 * 1000;
/// What was removed is remembered, for the devices that changed it before without a connection.
const REMEMBERED: i64 = 90 * DAY;

/// The one in use (`active`, that only has `theme`), the colors chosen for a theme of Keel, or a theme
/// the person made from one of them, with its name.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "appearance/", optional_fields)]
pub struct LookPiece {
    theme: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    name: Option<String>,
    /// The name of a suggestion or `#rrggbb`.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    accent: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    paper: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    chart: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "appearance/")]
pub struct LookPieceChange {
    key: String,
    /// `null` removes it.
    value: Option<LookPiece>,
    /// How long ago it was changed, in milliseconds: the clock of a device may be wrong.
    #[ts(type = "number")]
    ago: i64,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "appearance/")]
pub struct LookChange {
    changes: Vec<LookPieceChange>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "appearance/")]
pub struct Look {
    pieces: BTreeMap<String, LookPiece>,
}

#[derive(Clone, Serialize, Deserialize)]
pub struct Kept {
    value: Option<LookPiece>,
    /// In milliseconds, on the clock of the server.
    at: i64,
}

pub type Pieces = BTreeMap<String, Kept>;

fn is_id(text: &str) -> bool {
    (1..=MAX_KEY).contains(&text.len())
        && text.bytes().all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-')
}

fn is_color(text: &str) -> bool {
    text.strip_prefix('#').map_or_else(
        || is_id(text),
        |hex| {
            hex.len() == 6 && hex.bytes().all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
        },
    )
}

fn is_name(text: &str) -> bool {
    !text.trim().is_empty()
        && text.chars().count() <= MAX_NAME
        && !text.chars().any(char::is_control)
}

fn is_valid(c: &LookPieceChange) -> bool {
    is_id(&c.key)
        && c.value.as_ref().is_none_or(|v| {
            is_id(&v.theme)
                && v.name.as_deref().is_none_or(is_name)
                && [&v.accent, &v.paper, &v.chart]
                    .into_iter()
                    .flatten()
                    .all(|color| is_color(color))
        })
}

pub trait LookReads {
    fn pieces(&self) -> AppResult<Pieces>;
}

pub trait LookWrites {
    fn save_pieces(&self, pieces: &Pieces) -> AppResult<()>;
}

fn answer(all: Pieces) -> Look {
    Look { pieces: all.into_iter().filter_map(|(k, p)| Some((k, p.value?))).collect() }
}

pub fn show(s: &dyn LookReads) -> AppResult<Look> {
    Ok(answer(s.pieces()?))
}

impl LookChange {
    fn validate(&self) -> AppResult<()> {
        if self.changes.len() > MAX_PIECES || !self.changes.iter().all(is_valid) {
            return Err(AppError::Invalid(ErrorCode::InvalidData));
        }
        Ok(())
    }
}

/// How this person calls the Banker, if they gave it a name.
pub fn banker_name(s: &dyn LookReads) -> AppResult<Option<String>> {
    Ok(s.pieces()?.remove(BANKER).and_then(|p| p.value?.name))
}

/// Of each piece stays the most recent change, whichever device it comes from and whenever it arrives.
pub fn save(
    s: &(impl LookReads + LookWrites + ?Sized),
    d: LookChange,
    now: i64,
) -> AppResult<Look> {
    d.validate()?;
    let mut all = s.pieces()?;
    for change in d.changes {
        let at = now.saturating_sub(change.ago.max(0));
        if all.get(&change.key).is_none_or(|kept| kept.at <= at) {
            all.insert(change.key, Kept { value: change.value, at });
        }
    }
    all.retain(|_, p| p.value.is_some() || p.at > now - REMEMBERED);
    if all.len() > MAX_PIECES {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }

    s.save_pieces(&all)?;
    Ok(answer(all))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::cell::RefCell;

    #[derive(Default)]
    struct Device(RefCell<Pieces>);

    impl LookReads for Device {
        fn pieces(&self) -> AppResult<Pieces> {
            Ok(self.0.borrow().clone())
        }
    }

    impl LookWrites for Device {
        fn save_pieces(&self, pieces: &Pieces) -> AppResult<()> {
            self.0.replace(pieces.clone());
            Ok(())
        }
    }

    #[test]
    fn the_banker_has_the_name_it_was_given() {
        let device = Device::default();
        assert_eq!(banker_name(&device).unwrap(), None);
        let piece = |name: Option<&str>| LookPiece {
            theme: "calico".into(),
            name: name.map(Into::into),
            accent: None,
            paper: None,
            chart: None,
        };
        let change = |value| LookChange {
            changes: vec![LookPieceChange { key: BANKER.into(), value: Some(value), ago: 0 }],
        };
        save(&device, change(piece(Some("Nube"))), 100).unwrap();
        assert_eq!(banker_name(&device).unwrap().as_deref(), Some("Nube"));
        save(&device, change(piece(None)), 110).unwrap();
        assert_eq!(banker_name(&device).unwrap(), None);
    }

    #[test]
    fn an_older_offline_change_cannot_restore_a_recently_deleted_piece() {
        let device = Device::default();
        let change = |value, ago| LookChange {
            changes: vec![LookPieceChange { key: "mine".into(), value, ago }],
        };
        let theme =
            LookPiece { theme: "keel".into(), name: None, accent: None, paper: None, chart: None };
        save(&device, change(None, 0), 100).unwrap();
        let delayed = save(&device, change(Some(theme.clone()), 20), 110).unwrap();
        assert!(delayed.pieces.is_empty());
        let next = save(&device, change(Some(theme), 0), 120).unwrap();
        assert!(next.pieces.contains_key("mine"));
    }
}
