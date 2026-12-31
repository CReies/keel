//! Two devices that make the same category without seeing each other: only one stays, and what used the other one uses it.

use super::Change;
use keel_application::ids;
use rusqlite::{Connection, OptionalExtension, params};
use serde::Deserialize;

#[derive(Deserialize)]
struct Made {
    name: String,
    kind: String,
    parent_id: Option<String>,
}

/// Whether the category that it could not make was already there. From here on, naming its own is naming that one.
pub fn is_there(c: &Connection, change: &Change) -> rusqlite::Result<bool> {
    if (&*change.method, &*change.path) != ("POST", "/api/categories") {
        return Ok(false);
    }
    let Ok(made) = serde_json::from_slice::<Made>(&change.body) else { return Ok(false) };
    let sql = "SELECT id FROM categories
               WHERE kind = ?1 AND ifnull(parent_id, '') = ?2 AND name = ?3";
    let parent = made.parent_id.unwrap_or_default();
    let stays: Option<String> =
        c.query_row(sql, params![made.kind, parent, made.name.trim()], |f| f.get(0)).optional()?;
    let Some(stays) = stays else { return Ok(false) };
    let sql = "INSERT INTO same (gone, stays) VALUES (?1, ?2) ON CONFLICT DO NOTHING";
    c.execute(sql, [ids::first_of(&change.id), stays])?;
    Ok(true)
}

/// The same change, naming what stayed.
pub fn renamed(c: &Connection, mut change: Change) -> rusqlite::Result<Change> {
    let mut all = c.prepare_cached("SELECT gone, stays FROM same")?;
    let pairs = all.query_map([], |f| Ok((f.get::<_, String>(0)?, f.get::<_, String>(1)?)))?;
    for pair in pairs {
        let (gone, stays) = pair?;
        change.path = change.path.replace(&gone, &stays);
        change.body = replace(&change.body, gone.as_bytes(), stays.as_bytes());
    }
    Ok(change)
}

/// What it carried may not be text: it may have a file inside.
fn replace(body: &[u8], from: &[u8], to: &[u8]) -> Vec<u8> {
    let mut new = Vec::with_capacity(body.len());
    let mut left = body;
    while let Some(at) = left.windows(from.len()).position(|w| w == from) {
        new.extend_from_slice(&left[..at]);
        new.extend_from_slice(to);
        left = &left[at + from.len()..];
    }
    new.extend_from_slice(left);
    new
}

#[cfg(test)]
mod tests {
    use super::super::follow;
    use super::*;
    use crate::sqlite::db::blank;

    fn change(id: &str, path: &str, body: &str) -> Change {
        let (method, path, body) = ("POST".into(), path.into(), body.into());
        Change { id: id.into(), at: 7, method, path, kind: None, body }
    }

    #[test]
    fn what_used_the_repeated_one_uses_the_one_that_stayed() {
        let c = blank().unwrap();
        follow(&c, "phone").unwrap();
        let body = r#"{"name":" mercado ","kind":"expense","parent_id":"cotidianos"}"#;
        assert!(is_there(&c, &change("a", "/api/categories", body)).unwrap());

        let gone = ids::first_of("a");
        let used = change("b", &format!("/api/x/{gone}"), &format!("{{\"id\":\"{gone}\"}}\u{0}"));
        let here = renamed(&c, used).unwrap();
        assert_eq!(here, change("b", "/api/x/mercado", "{\"id\":\"mercado\"}\u{0}"));
    }

    #[test]
    fn one_with_the_same_name_in_another_place_is_another_one() {
        let c = blank().unwrap();
        follow(&c, "phone").unwrap();
        let body = r#"{"name":"Mercado","kind":"expense","parent_id":null}"#;
        assert!(!is_there(&c, &change("a", "/api/categories", body)).unwrap());
        assert!(!is_there(&c, &change("a", "/api/goals", body)).unwrap());
    }
}
