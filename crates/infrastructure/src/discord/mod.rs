//! The assistant through a Discord bot. Keel goes out to Discord, so no port has to be opened. There
//! is one bot for everyone: it only answers those who wrote it the code that Keel showed them, and
//! each one only about their own finances.

mod api;
mod chat;
mod gateway;
mod view;

pub use gateway::watch;

use crate::assistant::KeyState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::session::{Admin, Visitor, random};
use crate::web::JsonBody;
use crate::{AppState, Hub};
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
    /// Of the bot, which only the administrator can change.
    pub token: KeyState,
    pub connected: bool,
    /// Discord did not accept the token: it has to be written again.
    pub rejected: bool,
    pub bot_name: Option<String>,
    /// Where the bot is added to a server.
    pub invite: Option<String>,
    /// Who it answers about the finances of this user.
    pub linked: Option<String>,
    /// What that person has to write to it, while it lasts.
    pub code: Option<String>,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct DiscordInput {
    token: String,
}

struct Bot {
    token: String,
    app_id: String,
    name: String,
}

fn saved_bot(c: &Connection) -> ApiResult<Option<Bot>> {
    let sql = "SELECT token, app_id, bot_name FROM discord_bot WHERE id = 1";
    let row = |f: &rusqlite::Row| Ok(Bot { token: f.get(0)?, app_id: f.get(1)?, name: f.get(2)? });
    Ok(c.query_row(sql, [], row).optional()?)
}

fn status(c: &Connection, h: &Hub, user: &str) -> ApiResult<DiscordStatus> {
    let bot = saved_bot(c)?;
    let token = match &bot {
        None => KeyState::Missing,
        Some(b) if h.secrets.open(TOKEN, &b.token)?.is_some() => KeyState::Saved,
        Some(_) => KeyState::Unreadable,
    };
    let invite = bot.as_ref().map(|b| {
        // It asks for no permission: it only answers in private.
        format!(
            "https://discord.com/oauth2/authorize?client_id={}&scope=bot&permissions=0",
            b.app_id
        )
    });
    // The code only comes if it is still valid.
    let link: Option<(Option<String>, Option<String>)> = c
        .query_row(
            "SELECT discord_name, CASE WHEN code_expires_at > ?2 THEN code END
             FROM discord_links WHERE user_id = ?1",
            params![user, h.clock.seconds()],
            |f| Ok((f.get(0)?, f.get(1)?)),
        )
        .optional()?;
    let (linked, code) = link.unwrap_or_default();
    Ok(DiscordStatus {
        token,
        connected: h.discord.connected.load(Ordering::Relaxed),
        rejected: h.discord.rejected.load(Ordering::Relaxed),
        invite,
        bot_name: bot.map(|b| b.name),
        linked,
        code,
    })
}

pub async fn show(State(h): State<Hub>, v: Visitor) -> ApiResult<Json<DiscordStatus>> {
    h.system.clone().read(move |c| Ok(Json(status(c, &h, &v.person.id)?))).await
}

fn set_code(c: &Connection, user: &str, now: i64) -> ApiResult<()> {
    c.execute(
        "INSERT INTO discord_links (user_id, code, code_expires_at) VALUES (?1, ?2, ?3)
         ON CONFLICT (user_id) DO UPDATE SET code = excluded.code,
           code_expires_at = excluded.code_expires_at",
        params![user, random::<5>()?, now + CODE_LASTS],
    )?;
    Ok(())
}

/// Saves the token only if Discord recognizes it.
pub async fn save(
    Admin(person): Admin,
    State(h): State<Hub>,
    JsonBody(d): JsonBody<DiscordInput>,
) -> ApiResult<Json<DiscordStatus>> {
    let base = h.config.discord.clone().ok_or(ApiError::Invalid(ErrorCode::DiscordOff))?;
    let token = d.token.trim().to_owned();
    if token.is_empty() || token.len() > 200 || !token.bytes().all(|b| b.is_ascii_graphic()) {
        return Err(ApiError::Invalid(ErrorCode::DiscordTokenRejected));
    }
    let app = Api::new(base, token.clone()).application().await?;
    let h2 = h.clone();
    let status = h
        .system
        .write(move |c| {
            let sealed = h2.secrets.seal(TOKEN, &token)?;
            c.execute(
                "INSERT INTO discord_bot (id, token, app_id, bot_name) VALUES (1, ?1, ?2, ?3)
                 ON CONFLICT (id) DO UPDATE SET token = excluded.token, app_id = excluded.app_id,
                   bot_name = excluded.bot_name WHERE discord_bot.id = 1",
                [&sealed, &app.id, &app.name],
            )?;
            let sql = "SELECT 1 FROM discord_links WHERE user_id = ?1 AND discord_id IS NOT NULL";
            if !c.prepare(sql)?.exists([&person.id])? {
                set_code(c, &person.id, h2.clock.seconds())?;
            }
            h2.discord.rejected.store(false, Ordering::Relaxed);
            status(c, &h2, &person.id)
        })
        .await?;
    h.discord.changed.notify_one();
    Ok(Json(status))
}

/// Another code, to link the bot or to change the person it answers.
pub async fn new_code(State(h): State<Hub>, v: Visitor) -> ApiResult<Json<DiscordStatus>> {
    h.system
        .clone()
        .write(move |c| {
            if saved_bot(c)?.is_none() {
                return Err(ApiError::Invalid(ErrorCode::DiscordOff));
            }
            set_code(c, &v.person.id, h.clock.seconds())?;
            Ok(Json(status(c, &h, &v.person.id)?))
        })
        .await
}

/// The bot stops answering this user. The others do not notice.
pub async fn unlink(State(h): State<Hub>, v: Visitor) -> ApiResult<Json<DiscordStatus>> {
    h.system
        .clone()
        .write(move |c| {
            c.execute("DELETE FROM discord_links WHERE user_id = ?1", [&v.person.id])?;
            Ok(Json(status(c, &h, &v.person.id)?))
        })
        .await
}

/// Without a bot nobody stays linked.
pub async fn remove(Admin(person): Admin, State(h): State<Hub>) -> ApiResult<Json<DiscordStatus>> {
    let h2 = h.clone();
    let status = h
        .system
        .write(move |c| {
            c.execute("DELETE FROM discord_bot WHERE id = 1", [])?;
            c.execute("DELETE FROM discord_links WHERE user_id IS NOT NULL", [])?;
            h2.discord.rejected.store(false, Ordering::Relaxed);
            status(c, &h2, &person.id)
        })
        .await?;
    h.discord.changed.notify_one();
    Ok(Json(status))
}

/// Whose finances a Discord account may see, if any.
async fn owner_of(h: &Hub, discord_id: &str) -> ApiResult<Option<AppState>> {
    let id = discord_id.to_owned();
    let user: Option<String> = h
        .system
        .read(move |c| {
            let mut s = c.prepare_cached(
                "SELECT l.user_id FROM discord_links l JOIN users u ON u.id = l.user_id
                 WHERE l.discord_id = ?1 AND u.active = 1",
            )?;
            Ok(s.query_row([id], |f| f.get(0)).optional()?)
        })
        .await?;
    match user {
        Some(user) => Ok(Some(h.person(&user).await?)),
        None => Ok(None),
    }
}

/// The bot, if it has a token that can be read.
async fn bot(h: &Hub) -> ApiResult<Option<Api>> {
    let Some(base) = h.config.discord.clone() else { return Ok(None) };
    let secrets = h.secrets.clone();
    let token = h
        .system
        .read(move |c| match saved_bot(c)? {
            Some(b) => secrets.open(TOKEN, &b.token),
            None => Ok(None),
        })
        .await?;
    Ok(token.map(|t| Api::new(base, t)))
}
