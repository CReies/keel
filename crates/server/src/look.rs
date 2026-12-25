//! How each person wants Keel to look, the same on all their devices. The values of the themes are in
//! the web and in the app: here is only what was chosen, piece by piece, so that changing one on a
//! phone does not lose what was changed in another one on the computer.

use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::web::JsonBody;
use axum::Json;
use rusqlite::{Connection, OptionalExtension};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use ts_rs::TS;

const KEY: &str = "look";
const MAX_PIECES: usize = 100;
const MAX_KEY: usize = 40;
const MAX_NAME: usize = 40;
const DAY: i64 = 24 * 3600 * 1000;
/// What was removed is remembered, for the devices that changed it before without a connection.
const REMEMBERED: i64 = 90 * DAY;

/// The one in use (`active`, that only has `theme`), the colors chosen for a theme of Keel, or a theme
/// the person made from one of them, with its name.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, optional_fields)]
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
#[ts(export)]
pub struct LookPieceChange {
    key: String,
    /// `null` removes it.
    value: Option<LookPiece>,
    /// How long ago it was changed, in milliseconds: the clock of a device may be wrong.
    #[ts(type = "number")]
    ago: i64,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct LookChange {
    changes: Vec<LookPieceChange>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Look {
    pieces: BTreeMap<String, LookPiece>,
}

#[derive(Serialize, Deserialize)]
struct Kept {
    value: Option<LookPiece>,
    /// In milliseconds, on the clock of the server.
    at: i64,
}

type Pieces = BTreeMap<String, Kept>;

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

fn read(c: &Connection) -> ApiResult<Pieces> {
    let text: Option<String> = c
        .prepare_cached("SELECT value FROM settings WHERE key = ?1")?
        .query_row([KEY], |f| f.get(0))
        .optional()?;
    text.map_or_else(
        || Ok(Pieces::new()),
        |t| serde_json::from_str(&t).map_err(|e| ApiError::Internal(e.to_string())),
    )
}

fn answer(all: Pieces) -> Json<Look> {
    Json(Look { pieces: all.into_iter().filter_map(|(k, p)| Some((k, p.value?))).collect() })
}

pub async fn show(e: AppState) -> ApiResult<Json<Look>> {
    e.db.read(|c| Ok(answer(read(c)?))).await
}

/// Of each piece stays the most recent change, whichever device it comes from and whenever it arrives.
pub async fn save(e: AppState, JsonBody(d): JsonBody<LookChange>) -> ApiResult<Json<Look>> {
    if d.changes.len() > MAX_PIECES || !d.changes.iter().all(is_valid) {
        return Err(ApiError::Invalid(ErrorCode::InvalidData));
    }
    let now = e.clock.millis();
    e.db.write(move |c| {
        let mut all = read(c)?;
        for change in d.changes {
            let at = now.saturating_sub(change.ago.max(0));
            if all.get(&change.key).is_none_or(|kept| kept.at <= at) {
                all.insert(change.key, Kept { value: change.value, at });
            }
        }
        all.retain(|_, p| p.value.is_some() || p.at > now - REMEMBERED);
        if all.len() > MAX_PIECES {
            return Err(ApiError::Invalid(ErrorCode::InvalidData));
        }
        let text = serde_json::to_string(&all).map_err(|e| ApiError::Internal(e.to_string()))?;
        c.prepare_cached(
            "INSERT INTO settings (key, value) VALUES (?1, ?2)
             ON CONFLICT DO UPDATE SET value = excluded.value",
        )?
        .execute([KEY, &text])?;
        Ok(answer(all))
    })
    .await
}
