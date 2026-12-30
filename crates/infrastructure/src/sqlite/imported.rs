//! What each thing of a file became.

use crate::error::ApiResult;
use rusqlite::{Connection, OptionalExtension};

pub fn entity(c: &Connection, source: &str, kind: &str, key: &str) -> ApiResult<Option<String>> {
    Ok(c.prepare_cached(
        "SELECT entity_id FROM imported WHERE source = ?1 AND kind = ?2 AND key = ?3",
    )?
    .query_row([source, kind, key], |f| f.get(0))
    .optional()?)
}
