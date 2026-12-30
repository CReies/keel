//! Leaves someone's Keel as the day it was installed, but still theirs.

use crate::AppState;
use crate::error::{ApiError, ApiResult};
use crate::sqlite::{Sqlite, changes};
use crate::{backups, db};
use axum::Json;
use keel_application::language::{self, LanguageReads};
use keel_application::region::{self, RegionReads};
use rusqlite::{Connection, params_from_iter, types::Value};
use serde_json::json;

/// How they get in, where they live, how Keel looks, with who keeps the Banker company, and how the assistant is set
/// up. Every other table is emptied, also one added later.
pub const KEPT: &[&str] =
    &["settings", "companions", "sessions", "assistant", "assistant_usage", "discord"];

pub async fn start_over(e: AppState) -> ApiResult<Json<serde_json::Value>> {
    backups::before(&e, "delete-all").await?;
    e.db.write(|c| {
        clear(c)?;
        Ok(Json(json!({})))
    })
    .await
}

fn clear(c: &Connection) -> ApiResult<()> {
    // The tables point at each other: it is checked once all are empty.
    c.pragma_update(None, "defer_foreign_keys", true)?;
    let tables: Vec<String> = c
        .prepare(
            "SELECT name FROM sqlite_schema WHERE type = 'table' AND name NOT LIKE 'sqlite_%'",
        )?
        .query_map([], |f| f.get(0))?
        .collect::<Result<_, _>>()?;
    let stays = |t: &str| KEPT.contains(&t) || changes::TABLES.contains(&t);
    for table in tables.iter().filter(|t| !stays(t)) {
        c.execute(&format!("DELETE FROM \"{table}\""), [])?;
    }
    // The categories of a new installation.
    let new = db::blank().map_err(|x| ApiError::Internal(x.to_string()))?;
    let mut all = new
        .prepare("SELECT id, name, kind, parent_id, position, archived, system FROM categories")?;
    let mut rows = all.query([])?;
    let mut insert = c.prepare(
        "INSERT INTO categories (id, name, kind, parent_id, position, archived, system)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
    )?;
    while let Some(row) = rows.next()? {
        let values = (0..7).map(|i| row.get::<_, Value>(i)).collect::<Result<Vec<_>, _>>()?;
        insert.execute(params_from_iter(values))?;
    }
    let s = Sqlite(c);
    region::name_tax(&s, &s.region()?)?;
    language::name_categories(&s, s.language()?)?;
    Ok(())
}
