//! The assistant through a Discord bot. Keel goes out to Discord, so no port has to be opened. The
//! bot only answers the person who wrote it the code that Keel showed.

mod api;
mod chat;
mod gateway;
mod view;

pub use gateway::watch;

use crate::AppState;
use crate::assistant::KeyState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::web::JsonBody;
use api::Api;
use axum::{Json, extract::State};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use std::sync::atomic::{AtomicBool, Ordering};
use ts_rs::TS;

const TOKEN: &str = "discord-token";
const CODE_LASTS: i64 = 15 * 60;

/// What the task that listens to Discord shares with the rest.
#[derive(Default)]
pub struct Link {
    changed: tokio::sync::Notify,
    connected: AtomicBool,
    /// Discord no longer accepts the token.
    rejected: AtomicBool,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct DiscordStatus {
    pub token: KeyState,
    pub connected: bool,
    /// Discord did not accept the token: it has to be written again.
    pub rejected: bool,
    pub bot_name: Option<String>,
    /// Where the bot is added to a server.
    pub invite: Option<String>,
    /// The person it answers.
    pub linked: Option<String>,
    /// What that person has to write to it, while it lasts.
    pub code: Option<String>,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct DiscordInput {
    token: String,
}

struct Saved {
    token: String,
    app_id: String,
    bot_name: String,
    user_id: Option<String>,
    user_name: Option<String>,
    code: Option<String>,
    conversation_id: Option<String>,
}

/// `code` only comes if it is still valid.
fn saved(c: &Connection, now: i64) -> ApiResult<Option<Saved>> {
    Ok(c.query_row(
        "SELECT token, app_id, bot_name, user_id, user_name,
                CASE WHEN code_expires_at > ?1 THEN code END, conversation_id
         FROM discord WHERE id = 1",
        [now],
        |f| {
            Ok(Saved {
                token: f.get(0)?,
                app_id: f.get(1)?,
                bot_name: f.get(2)?,
                user_id: f.get(3)?,
                user_name: f.get(4)?,
                code: f.get(5)?,
                conversation_id: f.get(6)?,
            })
        },
    )
    .optional()?)
}

fn status(c: &Connection, e: &AppState) -> ApiResult<DiscordStatus> {
    let s = saved(c, e.clock.seconds())?;
    let token = match &s {
        None => KeyState::Missing,
        Some(s) if e.secrets.open(TOKEN, &s.token)?.is_some() => KeyState::Saved,
        Some(_) => KeyState::Unreadable,
    };
    let invite = s.as_ref().map(|s| {
        // It asks for no permission: it only answers in private.
        format!(
            "https://discord.com/oauth2/authorize?client_id={}&scope=bot&permissions=0",
            s.app_id
        )
    });
    Ok(DiscordStatus {
        token,
        connected: e.discord.connected.load(Ordering::Relaxed),
        rejected: e.discord.rejected.load(Ordering::Relaxed),
        invite,
        bot_name: s.as_ref().map(|s| s.bot_name.clone()),
        linked: s.as_ref().and_then(|s| s.user_name.clone()),
        code: s.and_then(|s| s.code),
    })
}

pub async fn show(State(e): State<AppState>) -> ApiResult<Json<DiscordStatus>> {
    e.db.clone().read(move |c| Ok(Json(status(c, &e)?))).await
}

fn set_code(c: &Connection, now: i64) -> ApiResult<()> {
    let mut bytes = [0_u8; 5];
    getrandom::fill(&mut bytes).map_err(|x| ApiError::Internal(x.to_string()))?;
    c.execute(
        "UPDATE discord SET code = ?1, code_expires_at = ?2 WHERE id = 1",
        params![hex::encode(bytes), now + CODE_LASTS],
    )?;
    Ok(())
}

/// Saves the token only if Discord recognizes it.
pub async fn save(
    State(e): State<AppState>,
    JsonBody(d): JsonBody<DiscordInput>,
) -> ApiResult<Json<DiscordStatus>> {
    let base = e.config.discord.clone().ok_or(ApiError::Invalid(ErrorCode::DiscordOff))?;
    let token = d.token.trim().to_owned();
    if token.is_empty() || token.len() > 200 || !token.bytes().all(|b| b.is_ascii_graphic()) {
        return Err(ApiError::Invalid(ErrorCode::DiscordTokenRejected));
    }
    let app = Api::new(base, token.clone()).application().await?;
    let e2 = e.clone();
    let status =
        e.db.write(move |c| {
            let sealed = e2.secrets.seal(TOKEN, &token)?;
            c.execute(
                "INSERT INTO discord (id, token, app_id, bot_name) VALUES (1, ?1, ?2, ?3)
                 ON CONFLICT (id) DO UPDATE SET token = excluded.token, app_id = excluded.app_id,
                   bot_name = excluded.bot_name WHERE discord.id = 1",
                [&sealed, &app.id, &app.name],
            )?;
            let now = e2.clock.seconds();
            if saved(c, now)?.is_some_and(|s| s.user_id.is_none()) {
                set_code(c, now)?;
            }
            e2.discord.rejected.store(false, Ordering::Relaxed);
            status(c, &e2)
        })
        .await?;
    e.discord.changed.notify_one();
    Ok(Json(status))
}

/// Another code, to link the bot or to change the person it answers.
pub async fn new_code(State(e): State<AppState>) -> ApiResult<Json<DiscordStatus>> {
    e.db.clone()
        .write(move |c| {
            let now = e.clock.seconds();
            if saved(c, now)?.is_none() {
                return Err(ApiError::Invalid(ErrorCode::DiscordOff));
            }
            set_code(c, now)?;
            Ok(Json(status(c, &e)?))
        })
        .await
}

pub async fn remove(State(e): State<AppState>) -> ApiResult<Json<DiscordStatus>> {
    let e2 = e.clone();
    let status =
        e.db.write(move |c| {
            c.execute("DELETE FROM discord WHERE id = 1", [])?;
            e2.discord.rejected.store(false, Ordering::Relaxed);
            status(c, &e2)
        })
        .await?;
    e.discord.changed.notify_one();
    Ok(Json(status))
}

/// The bot, if it has a token that can be read.
async fn bot(e: &AppState) -> ApiResult<Option<Api>> {
    let Some(base) = e.config.discord.clone() else { return Ok(None) };
    let state = e.clone();
    let token =
        e.db.read(move |c| match saved(c, 0)? {
            Some(s) => state.secrets.open(TOKEN, &s.token),
            None => Ok(None),
        })
        .await?;
    Ok(token.map(|t| Api::new(base, t)))
}
