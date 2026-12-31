//! The identifiers that Keel makes by itself.

use sha2::{Digest, Sha256};
use std::cell::RefCell;
use uuid::Uuid;

thread_local! {
    /// The change that is being done, and how many it asked for.
    static FROM: RefCell<Option<(String, u64)>> = const { RefCell::new(None) };
}

/// While there is one, the identifiers come from it: done again on another device, they are the same.
/// Only where a whole change is done in one thread, as in the browser.
pub fn come_from(change: Option<String>) {
    FROM.set(change.map(|c| (c, 0)));
}

pub fn new() -> String {
    let asked = FROM.with_borrow_mut(|from| {
        let (change, n) = from.as_mut()?;
        *n += 1;
        Some(format!("{change} {n}"))
    });
    asked.map_or_else(|| Uuid::now_v7().to_string(), |text| of(&text))
}

/// The first one that a change makes.
pub fn first_of(change: &str) -> String {
    of(&format!("{change} 1"))
}

/// Always the same one for the same text.
pub fn of(text: &str) -> String {
    let mut bytes = [0_u8; 16];
    bytes.copy_from_slice(&Sha256::digest(text)[..16]);
    uuid::Builder::from_custom_bytes(bytes).into_uuid().to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_change_done_again_makes_the_same_ones() {
        let made = || {
            come_from(Some("a change".into()));
            let ids = [new(), new()];
            come_from(None);
            ids
        };
        let ids = made();
        assert_eq!(ids, made());
        assert_eq!(ids[0], first_of("a change"));
        assert_ne!(ids[0], ids[1]);
        assert!(ids.iter().all(|id| Uuid::parse_str(id).is_ok()));
        assert_ne!(new(), new());
    }
}
