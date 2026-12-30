//! The settings of the bots: which one there is and whom it answers.

use super::{Service, links};
use crate::assistant::KeyState;
use crate::error::{ApiError, ApiResult};
use crate::http::JsonBody;
use crate::session::{Admin, Visitor};
use crate::{Hub, discord, telegram};
use axum::{
    Json, Router,
    extract::State,
    routing::{delete, get, post},
};
use keel_application::chats::{BotInput, BotStatus, check_token};
use rusqlite::Connection;
use std::sync::atomic::Ordering;

pub fn routes(s: Service) -> Router<Hub> {
    let path = format!("/{}", s.code());
    Router::new()
        .route(
            &path,
            get(move |h, v| show(s, h, v))
                .put(move |a, h, d| save(s, a, h, d))
                .delete(move |a, h| remove(s, a, h)),
        )
        .route(&format!("{path}/code"), post(move |h, v| new_code(s, h, v)))
        .route(&format!("{path}/link"), delete(move |h, v| unlink(s, h, v)))
}

fn invite(s: Service, bot: &links::Bot, code: Option<&String>) -> Option<String> {
    match s {
        // It asks for no permission: it only answers in private.
        Service::Discord => Some(format!(
            "https://discord.com/oauth2/authorize?client_id={}&scope=bot&permissions=0",
            bot.app_id
        )),
        // Opening it is enough: Telegram writes the code by itself.
        Service::Telegram => code.map(|code| format!("https://t.me/{}?start={code}", bot.name)),
    }
}

fn status(c: &Connection, h: &Hub, s: Service, user: &str) -> ApiResult<BotStatus> {
    let bot = links::saved_bot(c, s)?;
    let token = match &bot {
        None => KeyState::Missing,
        Some(b) if h.secrets.open(&links::purpose(s), &b.token)?.is_some() => KeyState::Saved,
        Some(_) => KeyState::Unreadable,
    };
    let (linked, code) = links::link_of(c, s, user, h.clock.seconds())?;
    let link = s.link(h);
    Ok(BotStatus {
        token,
        connected: link.connected.load(Ordering::Relaxed),
        rejected: link.rejected.load(Ordering::Relaxed),
        invite: bot.as_ref().and_then(|b| invite(s, b, code.as_ref())),
        bot_name: bot.map(|b| b.name),
        linked,
        code,
    })
}

async fn show(s: Service, State(h): State<Hub>, v: Visitor) -> ApiResult<Json<BotStatus>> {
    h.system.clone().read(move |c| Ok(Json(status(c, &h, s, &v.person.id)?))).await
}

/// Saves the token only if the service recognizes it.
async fn save(
    s: Service,
    Admin(person): Admin,
    State(h): State<Hub>,
    JsonBody(d): JsonBody<BotInput>,
) -> ApiResult<Json<BotStatus>> {
    let base = s.base(&h.config).ok_or(ApiError::Invalid(s.off()))?;
    let token = check_token(&d.token).ok_or(ApiError::Invalid(s.token_rejected()))?;
    let bot = match s {
        Service::Discord => discord::identify(base, token.clone()).await?,
        Service::Telegram => telegram::identify(base, token.clone()).await?,
    };
    let h2 = h.clone();
    let status = h
        .system
        .write(move |c| {
            links::save_bot(c, s, &h2.secrets.seal(&links::purpose(s), &token)?, &bot)?;
            if !links::is_linked(c, s, &person.id)? {
                links::set_code(c, s, &person.id, h2.clock.seconds())?;
            }
            s.link(&h2).rejected.store(false, Ordering::Relaxed);
            status(c, &h2, s, &person.id)
        })
        .await?;
    s.link(&h).changed.notify_one();
    Ok(Json(status))
}

/// Another code, to link the bot or to change the person it answers.
async fn new_code(s: Service, State(h): State<Hub>, v: Visitor) -> ApiResult<Json<BotStatus>> {
    h.system
        .clone()
        .write(move |c| {
            if links::saved_bot(c, s)?.is_none() {
                return Err(ApiError::Invalid(s.off()));
            }
            links::set_code(c, s, &v.person.id, h.clock.seconds())?;
            Ok(Json(status(c, &h, s, &v.person.id)?))
        })
        .await
}

/// The bot stops answering this user. The others do not notice.
async fn unlink(s: Service, State(h): State<Hub>, v: Visitor) -> ApiResult<Json<BotStatus>> {
    h.system
        .clone()
        .write(move |c| {
            links::unlink(c, s, &v.person.id)?;
            Ok(Json(status(c, &h, s, &v.person.id)?))
        })
        .await
}

async fn remove(
    s: Service,
    Admin(person): Admin,
    State(h): State<Hub>,
) -> ApiResult<Json<BotStatus>> {
    let h2 = h.clone();
    let status = h
        .system
        .write(move |c| {
            links::forget_bot(c, s)?;
            s.link(&h2).rejected.store(false, Ordering::Relaxed);
            status(c, &h2, s, &person.id)
        })
        .await?;
    s.link(&h).changed.notify_one();
    Ok(Json(status))
}
