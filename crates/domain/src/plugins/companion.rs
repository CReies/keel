//! The card of a companion of the Banker: which drawings it brings and how it behaves. It has no code.

use super::line;
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use ts_rs::TS;

/// Of a drawing, in pixels.
pub const WIDTH: u32 = 32;
pub const HEIGHT: u32 = 26;
const MAX_WORDS: usize = 24;
const MAX_SAYS: usize = 6;
/// Whoever chooses it is known by a longer name, that has a limit of its own.
const MAX_ID: usize = 36;

/// Everything a companion may be doing, in the order in which the web and the app know it.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "companion/")]
pub enum Frame {
    Walk0,
    Walk1,
    Walk2,
    Walk3,
    Run0,
    Run1,
    Sit0,
    Sit1,
    Blink,
    Talk,
    Think,
    Sleep0,
    Sleep1,
    Held0,
    Held1,
    Fall,
    Happy,
    Squat,
    Roar,
}

use Frame::{
    Blink, Fall, Happy, Held0, Held1, Roar, Run0, Run1, Sit0, Sit1, Sleep0, Sleep1, Squat, Talk,
    Think, Walk0, Walk1, Walk2, Walk3,
};

const ALL: [Frame; 19] = [
    Walk0, Walk1, Walk2, Walk3, Run0, Run1, Sit0, Sit1, Blink, Talk, Think, Sleep0, Sleep1, Held0,
    Held1, Fall, Happy, Squat, Roar,
];
/// Without these there is nothing to take the others from.
const NEEDED: [Frame; 4] = [Walk0, Walk1, Sit0, Sleep0];

impl Frame {
    /// As it is written in a card.
    pub fn name(self) -> String {
        format!("{self:?}").to_lowercase()
    }

    /// The one that is seen if it was not drawn. It always ends in one of the needed ones.
    const fn instead(self) -> Self {
        match self {
            Walk0 | Walk2 | Run0 | Roar => Walk0,
            Walk1 | Walk3 | Run1 | Fall => Walk1,
            Sit0 | Sit1 | Blink | Talk | Think | Happy | Squat => Sit0,
            Sleep0 | Sleep1 => Sleep0,
            Held0 => Fall,
            Held1 => Held0,
        }
    }
}

/// How it would rather go around.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "companion/")]
pub enum Pace {
    #[default]
    Walks,
    Runs,
}

/// What leaves it when it is touched.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "companion/")]
pub enum Gift {
    #[default]
    Hearts,
    Fire,
    Sparks,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct CompanionCard {
    /// What each drawing of its picture is, from left to right.
    pub frames: Vec<Frame>,
    /// What it answers when it is touched. The first one, more often.
    pub says: Vec<String>,
    #[serde(default)]
    pub pace: Pace,
    #[serde(default)]
    pub gives: Gift,
}

impl CompanionCard {
    pub(super) fn check(&self, id: &str) -> Result<(), String> {
        if id.len() > MAX_ID {
            return Err(format!("the `id` of a companion has {MAX_ID} characters at most"));
        }
        if self.frames.iter().collect::<HashSet<_>>().len() != self.frames.len() {
            return Err("`companion.frames` has one twice".into());
        }
        if NEEDED.iter().any(|f| !self.frames.contains(f)) {
            return Err("`companion.frames` needs at least walk0, walk1, sit0 and sleep0".into());
        }
        if self.says.is_empty() || self.says.len() > MAX_SAYS {
            return Err(format!("`companion.says` has between 1 and {MAX_SAYS}"));
        }
        self.says.iter().try_for_each(|s| line("companion.says", s, MAX_WORDS))
    }

    /// For everything it may be doing, the drawing that is seen.
    pub fn seen(&self) -> impl Iterator<Item = (Frame, Frame)> {
        let drawn = |mut f: Frame| {
            while !self.frames.contains(&f) && f != f.instead() {
                f = f.instead();
            }
            f
        };
        ALL.into_iter().map(move |f| (f, drawn(f)))
    }

    /// The same, by its place in the picture.
    pub fn cells(&self) -> Vec<u8> {
        let place = |f| self.frames.iter().position(|x| *x == f).unwrap_or_default();
        self.seen().map(|(_, f)| u8::try_from(place(f)).unwrap_or_default()).collect()
    }

    /// How wide its picture is, in pixels.
    pub fn width(&self) -> u32 {
        WIDTH * u32::try_from(self.frames.len()).unwrap_or_default()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn card(frames: &[Frame]) -> CompanionCard {
        CompanionCard {
            frames: frames.to_vec(),
            says: vec!["Hey".into()],
            pace: Pace::Walks,
            gives: Gift::Hearts,
        }
    }

    #[test]
    fn what_was_not_drawn_comes_from_the_rest() {
        let four = card(&[Sit0, Walk0, Walk1, Sleep0]);
        assert_eq!(four.check("plum"), Ok(()));
        assert_eq!(four.cells(), [1, 2, 1, 2, 1, 2, 0, 0, 0, 0, 0, 3, 3, 2, 2, 2, 0, 0, 1]);
        // A drawing of its own is always better.
        let more = card(&[Walk0, Walk1, Sit0, Sleep0, Held0, Roar]);
        assert_eq!(more.cells()[13..], [4, 4, 1, 2, 2, 5]);
        assert!(ALL.iter().all(|f| serde_json::json!(f) == f.name()));
        let whole = card(&ALL);
        assert_eq!(whole.cells(), (0..19).collect::<Vec<u8>>());
        assert_eq!(whole.width(), 608);
    }

    #[test]
    fn a_card_that_cannot_be_drawn_says_why() {
        let bad = |c: CompanionCard| c.check("plum").unwrap_err();
        assert!(bad(card(&[Walk0, Walk1, Sit0])).contains("sleep0"));
        assert!(bad(card(&[Walk0, Walk1, Sit0, Sleep0, Sit0])).contains("twice"));
        let said = |says: Vec<String>| CompanionCard { says, ..card(&NEEDED) };
        assert!(bad(said(vec![])).contains("says"));
        assert!(bad(said(vec!["a".repeat(25)])).contains("24"));
        assert!(bad(said(vec!["a\u{202e}b".into()])).contains("not seen"));
        assert!(card(&NEEDED).check(&"a".repeat(37)).is_err());
    }
}
