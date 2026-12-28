//! Which of the drawings of a companion are its own, and which one is seen for the others.

use keel_application::companions::KeptCompanion;
use std::fmt::Write;

pub fn describe(c: &KeptCompanion) -> String {
    let m = &c.manifest;
    let mut out = format!("{} {}, by {}. It can be added.\n", m.name, m.version, m.author);
    let Some(card) = &m.companion else { return out };
    let _ = writeln!(out, "When it is touched it says: {}", card.says.join(" / "));
    let _ = writeln!(out, "It brings {} drawings. For each thing it does:", card.frames.len());
    for (frame, from) in card.seen() {
        let how = if frame == from { "its own".to_owned() } else { format!("as {}", from.name()) };
        let _ = writeln!(out, "  {:<7} {how}", frame.name());
    }
    out
}
