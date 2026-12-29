//! The companions of the Banker that each person brings: a card and a picture. Only that person has them.

use crate::error::{AppError, AppResult, ErrorCode};
use keel_domain::plugins::companion::{CompanionCard, Frame, Gift, Pace};
use keel_domain::plugins::{Manifest, Version};
use serde::Serialize;
use ts_rs::TS;

/// So that none is taken for one of Keel.
const OWN: &str = "own-";
const MAX: usize = 12;

/// One that was opened, and its card and its picture agree.
#[derive(Debug, Clone)]
pub struct KeptCompanion {
    pub manifest: Manifest,
    /// A PNG in base64: one drawing after another.
    pub picture: String,
}

pub trait CompanionReads {
    /// In the order in which they were added.
    fn companions(&self) -> AppResult<Vec<KeptCompanion>>;
}

pub trait CompanionWrites: CompanionReads {
    /// Takes the place of the one with the same identifier.
    fn save_companion(&self, c: &KeptCompanion, now: i64) -> AppResult<()>;
    /// Whether there was one.
    fn delete_companion(&self, id: &str) -> AppResult<bool>;
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "companion/")]
pub struct Companion {
    /// How the look of the person names it.
    pub id: String,
    pub name: String,
    pub version: Version,
    pub author: String,
    pub description: String,
    pub says: Vec<String>,
    pub pace: Pace,
    pub gives: Gift,
    /// What each drawing of its picture is.
    pub frames: Vec<Frame>,
    /// For each frame that Keel knows, in its order, which of the drawings is seen.
    pub cells: Vec<u8>,
    /// A PNG in base64.
    pub picture: String,
}

impl Companion {
    fn of(c: &KeptCompanion) -> Option<Self> {
        let m = &c.manifest;
        let CompanionCard { frames, says, pace, gives } = m.companion.as_ref()?;
        Some(Self {
            id: format!("{OWN}{}", m.id),
            name: m.name.clone(),
            version: m.version,
            author: m.author.clone(),
            description: m.description.clone(),
            says: says.clone(),
            pace: *pace,
            gives: *gives,
            frames: frames.clone(),
            cells: m.companion.as_ref()?.cells(),
            picture: c.picture.clone(),
        })
    }
}

/// What would be added from a file.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "companion/")]
pub struct CompanionPreview {
    pub companion: Companion,
    /// The version that would be replaced.
    pub replaces: Option<Version>,
}

fn shown(c: &KeptCompanion) -> AppResult<Companion> {
    Companion::of(c).ok_or(AppError::Invalid(ErrorCode::CompanionExpected))
}

pub fn list(s: &(impl CompanionReads + ?Sized)) -> AppResult<Vec<Companion>> {
    Ok(s.companions()?.iter().filter_map(Companion::of).collect())
}

/// The version that is there, if there is room for it.
fn check_room(all: &[KeptCompanion], new: &KeptCompanion) -> AppResult<Option<Version>> {
    let before = all.iter().find(|c| c.manifest.id == new.manifest.id);
    if before.is_none() && all.len() >= MAX {
        return Err(AppError::Conflict(ErrorCode::TooManyCompanions { max: MAX }));
    }
    Ok(before.map(|c| c.manifest.version))
}

pub fn preview(
    s: &(impl CompanionReads + ?Sized),
    new: &KeptCompanion,
) -> AppResult<CompanionPreview> {
    let replaces = check_room(&s.companions()?, new)?;
    Ok(CompanionPreview { companion: shown(new)?, replaces })
}

pub fn add(
    s: &(impl CompanionWrites + ?Sized),
    new: &KeptCompanion,
    now: i64,
) -> AppResult<Companion> {
    check_room(&s.companions()?, new)?;
    let companion = shown(new)?;
    s.save_companion(new, now)?;
    Ok(companion)
}

/// Whoever had chosen it is left without company, and has it again if it comes back.
pub fn remove(s: &(impl CompanionWrites + ?Sized), id: &str) -> AppResult<()> {
    let gone = id.strip_prefix(OWN).map_or(Ok(false), |id| s.delete_companion(id))?;
    gone.then_some(()).ok_or(AppError::NotFound(ErrorCode::CompanionNotFound))
}
