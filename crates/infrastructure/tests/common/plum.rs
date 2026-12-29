//! A made-up companion, with a card and four drawings.

use super::bank::zipped;
use serde_json::Value;

const CARD: &str = include_str!("../plugin/companion.json");
pub const PICTURE: &[u8] = include_bytes!("../plugin/companion.png");

/// With changes in its card.
pub fn demo(fields: Value) -> Vec<u8> {
    drawn(fields, PICTURE)
}

pub fn drawn(fields: Value, picture: &[u8]) -> Vec<u8> {
    let card = super::with(serde_json::from_str(CARD).unwrap(), fields).to_string();
    zipped(&[("plugin.json", card.as_bytes()), ("companion.png", picture)])
}
