//! What is said to the bot and what it answers.

use super::api::Api;
use super::{owner_of, view};
use crate::assistant::{
    self, Book, ChatRole, Incoming, Media, MessageStatus, confirm_one, resolve_cancel, undo_one,
};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::{AppState, Hub};
use keel_application::input::check_id;
use keel_application::transactions;
use rusqlite::{OptionalExtension, params};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::time::Duration;
use tokio::sync::mpsc;
use uuid::Uuid;

/// After a while without talking, a new conversation starts: the old one would only cost more.
const SILENCE: i64 = 6 * 60 * 60;
const MAX_FILE: u64 = 20 * 1024 * 1024;

pub fn is_private(m: &Value) -> bool {
    m["guild_id"].is_null() && m["author"]["bot"] != true && m["author"]["id"].is_string()
}

async fn say(api: &Api, channel: &str, body: Value) {
    if let Err(x) = api.call(format!("/channels/{channel}/messages"), Some(body)).await {
        tracing::warn!(error = ?x, "an answer did not reach Discord");
    }
}

/// Discord accepts up to 2000 characters per message.
async fn say_text(api: &Api, channel: &str, content: &str) {
    let chars: Vec<char> = content.chars().collect();
    for part in chars.chunks(1900) {
        say(api, channel, view::text(&part.iter().collect::<String>())).await;
    }
}

/// The messages of each user wait only for their own: one at a time and in order, since the photo
/// and its explanation may come separately.
#[derive(Default)]
pub struct Lines(HashMap<String, mpsc::Sender<(Api, String, Value)>>);

pub async fn on_message(h: &Hub, lines: &mut Lines, api: Api, m: Value) {
    // It goes in the address of the answer.
    let digits = |t: &&str| !t.is_empty() && t.bytes().all(|b| b.is_ascii_digit());
    let Some(channel) = m["channel_id"].as_str().filter(digits).map(str::to_owned) else { return };
    let e = match who(h, &api, &channel, &m).await {
        Ok(Some(e)) => e,
        Ok(None) => return,
        Err(x) => return failed(&api, &channel, &x).await,
    };
    let line = lines.0.entry(e.user.to_string()).or_insert_with(|| {
        let (line, mut next) = mpsc::channel::<(Api, String, Value)>(100);
        let h = h.clone();
        tokio::spawn(async move {
            while let Some((api, channel, m)) = next.recv().await {
                if let Err(x) = answer(&h, &e, &api, &channel, &m).await {
                    failed(&api, &channel, &x).await;
                }
            }
        });
        line
    });
    if line.try_send((api, channel, m)).is_err() {
        tracing::warn!("too many Discord messages at once: one was ignored");
    }
}

async fn failed(api: &Api, channel: &str, x: &ApiError) {
    if let ApiError::Internal(detail) = x {
        tracing::error!(%detail, "a Discord message could not be answered");
    }
    let body = match code_of(x) {
        Some(ErrorCode::AssistantLimit) => view::limit_reached(),
        code => view::text(explain(code)),
    };
    say(api, channel, body).await;
}

async fn answer(h: &Hub, e: &AppState, api: &Api, channel: &str, m: &Value) -> ApiResult<()> {
    let content = m["content"].as_str().unwrap_or_default().trim().to_owned();
    let command = content.trim_start_matches('/').to_lowercase();
    if ["nueva", "nuevo", "nueva conversación", "nueva conversacion"].contains(&command.as_str()) {
        set_conversation(h, e, None).await?;
        say_text(api, channel, "Listo, conversación nueva. La anterior sigue en Keel.").await;
        return Ok(());
    }

    let writing = typing(api, channel);
    let done = reply(h, e, api, channel, m, content).await;
    writing.abort();
    done
}

async fn set_conversation(h: &Hub, e: &AppState, id: Option<String>) -> ApiResult<()> {
    let user = e.user.clone();
    h.system
        .write(move |c| {
            c.execute(
                "UPDATE discord_links SET conversation_id = ?2 WHERE user_id = ?1",
                params![&*user, id],
            )?;
            Ok(())
        })
        .await
}

/// It says that it is writing until it is stopped.
fn typing(api: &Api, channel: &str) -> tokio::task::JoinHandle<()> {
    let (api, path) = (api.clone(), format!("/channels/{channel}/typing"));
    tokio::spawn(async move {
        while api.call(path.clone(), Some(json!({}))).await.is_ok() {
            tokio::time::sleep(Duration::from_secs(8)).await;
        }
    })
}

/// Whose finances the message is about. The code of a user is also attended to here, whoever writes
/// it: it never reaches the model.
async fn who(h: &Hub, api: &Api, channel: &str, m: &Value) -> ApiResult<Option<AppState>> {
    let author = m["author"]["id"].as_str().unwrap_or_default().to_owned();
    let name = m["author"]["global_name"].as_str().or(m["author"]["username"].as_str());
    let name: String = name.unwrap_or("Discord").chars().take(60).collect();
    let content = m["content"].as_str().unwrap_or_default().trim().to_lowercase();
    let (id, now) = (author.clone(), h.clock.seconds());
    let (met, waiting) = h
        .system
        .write(move |c| {
            let user: Option<String> = c
                .prepare_cached(
                    "SELECT l.user_id FROM discord_links l JOIN users u ON u.id = l.user_id
                     WHERE l.code = ?1 AND l.code_expires_at > ?2 AND u.active = 1",
                )?
                .query_row(params![content, now], |f| f.get(0))
                .optional()?;
            let Some(user) = user else {
                let sql =
                    "SELECT 1 FROM discord_links WHERE discord_id IS NULL AND code_expires_at > ?1";
                return Ok((false, c.prepare_cached(sql)?.exists([now])?));
            };
            // One Discord account sees the finances of only one user: the last code wins.
            c.execute(
                "DELETE FROM discord_links WHERE discord_id = ?1 AND user_id <> ?2",
                [&id, &user],
            )?;
            c.execute(
                "UPDATE discord_links SET discord_id = ?2, discord_name = ?3, code = NULL,
                   code_expires_at = NULL, conversation_id = NULL WHERE user_id = ?1",
                [&user, &id, &name],
            )?;
            Ok((true, false))
        })
        .await?;
    if met {
        let welcome = "Listo, ya te reconozco y te respondo solo sobre tus finanzas. Cuéntame qué compraste, \
                       mándame la foto del recibo o una nota de voz, o hazme una pregunta. Escribe «nueva» \
                       para empezar otra conversación.";
        say_text(api, channel, welcome).await;
        return Ok(None);
    }
    let known = owner_of(h, &author).await?;
    if known.is_none() && waiting {
        let hint = "Hola. Para empezar, escríbeme el código que aparece en Keel, en los ajustes del Banker.";
        say_text(api, channel, hint).await;
    }
    Ok(known)
}

/// The same message always gets the same identifier: if Discord repeats it, nothing is repeated.
fn message_id(id: &str) -> String {
    let hash = Sha256::digest(format!("discord:{id}"));
    let mut bytes = [0_u8; 16];
    bytes.copy_from_slice(&hash[..16]);
    uuid::Builder::from_custom_bytes(bytes).into_uuid().to_string()
}

async fn reply(
    h: &Hub,
    e: &AppState,
    api: &Api,
    channel: &str,
    m: &Value,
    text: String,
) -> ApiResult<()> {
    let mut message = Incoming {
        id: message_id(m["id"].as_str().unwrap_or_default()),
        text,
        ..Incoming::default()
    };
    for a in m["attachments"].as_array().into_iter().flatten() {
        let unknown = || ApiError::Invalid(ErrorCode::FileNotSupported);
        let kind = a["content_type"].as_str().unwrap_or_default();
        let sound = kind.starts_with("audio/");
        if !sound && !kind.starts_with("image/") || a["size"].as_u64().unwrap_or(0) > MAX_FILE {
            return Err(unknown());
        }
        let bytes = api.download(a["url"].as_str().unwrap_or_default()).await?;
        let bytes = bytes.ok_or_else(unknown)?;
        if sound {
            message.voice = Some(Media::audio(bytes).ok_or_else(unknown)?);
            message.seconds = a["duration_secs"].as_number().and_then(|n| {
                let whole = n.to_string().split('.').next()?.parse::<i64>().ok()?;
                Some(whole.saturating_add(1))
            });
        } else {
            message.photos.push(Media::image(bytes).ok_or_else(unknown)?);
        }
    }
    let was_voice = message.voice.is_some();

    let now = e.clock.seconds();
    let user = e.user.clone();
    let last: Option<String> = h
        .system
        .read(move |c| {
            let sql = "SELECT conversation_id FROM discord_links WHERE user_id = ?1";
            Ok(c.query_row(sql, [&*user], |f| f.get(0)).optional()?.flatten())
        })
        .await?;
    let recent =
        e.db.read(move |c| {
            let Some(id) = last else { return Ok(None) };
            let sql = "SELECT 1 FROM conversations WHERE id = ?1 AND updated_at > ?2";
            Ok(c.prepare_cached(sql)?.exists(params![id, now - SILENCE])?.then_some(id))
        })
        .await?;
    let conversation = recent.unwrap_or_else(|| Uuid::now_v7().to_string());
    message.conversation_id.clone_from(&conversation);
    let id = message.id.clone();
    let Some(message) = assistant::receive(e, message).await? else { return Ok(()) };
    set_conversation(h, e, Some(conversation.clone())).await?;
    assistant::answer(e, message).await;

    let state = e.clone();
    let (talk, book) =
        e.db.read(move |c| {
            let talk = assistant::read(c, &conversation, state.clock.seconds())?;
            Ok((talk, Book::read(&crate::sqlite::Sqlite(c), state.clock.today())?))
        })
        .await?;
    let mut after = talk.messages.into_iter().skip_while(|x| x.id != id);
    let Some(mine) = after.next() else { return Ok(()) };
    if was_voice && !mine.text.is_empty() {
        say_text(api, channel, &format!("Entendí: «{}»", mine.text)).await;
    }
    if mine.status == MessageStatus::Failed {
        // The web has the reason with its text; here it is told from its code.
        let code = mine.error.as_ref().and_then(|x| x["code"].as_str()).unwrap_or_default();
        say_text(api, channel, explain_code(code)).await;
        return Ok(());
    }
    for x in after.take_while(|x| x.role == ChatRole::Assistant) {
        say_text(api, channel, &x.text).await;
        for p in &x.proposals {
            say(api, channel, view::card(&book, p)).await;
        }
    }
    Ok(())
}

pub async fn on_interaction(h: &Hub, api: &Api, d: &Value) {
    let plain = |t: &&str| {
        !t.is_empty() && t.bytes().all(|b| b.is_ascii_alphanumeric() || b"-_.".contains(&b))
    };
    let (Some(id), Some(token)) =
        (d["id"].as_str().filter(plain), d["token"].as_str().filter(plain))
    else {
        return;
    };
    let answer = match interact(h, d).await {
        Ok(v) => v,
        Err(x) => {
            if let ApiError::Internal(detail) = &x {
                tracing::error!(%detail, "a Discord button could not be answered");
            }
            private(explain(code_of(&x)))
        }
    };
    if let Err(x) = api.call(format!("/interactions/{id}/{token}/callback"), Some(answer)).await {
        tracing::warn!(error = ?x, "the answer to a button did not reach Discord");
    }
}

/// Only for the one who pressed the button.
fn private(content: &str) -> Value {
    json!({ "type": 4, "data": { "content": content, "flags": 64, "allowed_mentions": { "parse": [] } } })
}

async fn interact(h: &Hub, d: &Value) -> ApiResult<Value> {
    let user = d["user"]["id"].as_str().or(d["member"]["user"]["id"].as_str()).unwrap_or_default();
    // The proposal is looked for only among those of this person.
    let Some(e) = &owner_of(h, user).await? else {
        return Ok(private("Este bot es privado."));
    };
    let action = d["data"]["custom_id"].as_str().unwrap_or_default();
    if action == "unlock" {
        let state = e.clone();
        e.db.write(move |c| assistant::go_past_limit(c, &state)).await?;
        return Ok(private("Listo, sigue este mes. Vuelve a enviarme el mensaje."));
    }
    let (action, id) = action.split_once(':').unwrap_or_default();
    let (action, id) = (action.to_owned(), check_id(id)?);
    if action == "m" {
        revise(e, &id, &d["data"]).await?;
    }
    let state = e.clone();
    e.db.write(move |c| {
        let now = state.clock.seconds();
        match action.as_str() {
            "c" => drop(confirm_one(c, &state, &id, None)?),
            "x" => resolve_cancel(c, &state, &id)?,
            "u" => undo_one(c, &state, &id)?,
            _ => {}
        }
        let book = Book::read(&crate::sqlite::Sqlite(c), state.clock.today())?;
        let p = assistant::view(c, &id, now)?;
        if action == "e" && p.status == assistant::ProposalStatus::Open {
            return Ok(json!({ "type": 9, "data": view::form(c, &book, &p)? }));
        }
        // The message of the button is redrawn with what happened.
        Ok(json!({ "type": 7, "data": view::card(&book, &p) }))
    })
    .await
}

/// What was corrected in the form. It is checked first, and it still has to be confirmed.
async fn revise(e: &AppState, id: &str, form: &Value) -> ApiResult<()> {
    let (state, form, id) = (e.clone(), form.clone(), id.to_owned());
    let d =
        e.db.preview(move |c| {
            let now = state.clock.seconds();
            let book = Book::read(&crate::sqlite::Sqlite(c), state.clock.today())?;
            let d = view::apply(&book, &assistant::view(c, &id, now)?.data, &form)?;
            assistant::revise(c, &id, &d, now)?;
            transactions::record(&Sqlite(c), &d, now)?;
            Ok(d)
        })
        .await?;
    let now = e.clock.seconds();
    e.db.write(move |c| assistant::revise(c, &d.id, &d, now)).await
}

fn code_of(e: &ApiError) -> Option<&ErrorCode> {
    match e {
        ApiError::Invalid(c)
        | ApiError::Forbidden(c)
        | ApiError::NotFound(c)
        | ApiError::Conflict(c) => Some(c),
        _ => None,
    }
}

fn explain(code: Option<&ErrorCode>) -> &'static str {
    let code = code.and_then(|c| serde_json::to_value(c).ok());
    explain_code(code.as_ref().and_then(|c| c["code"].as_str()).unwrap_or_default())
}

/// The ones that can happen here. The web has the text of all of them.
fn explain_code(code: &str) -> &'static str {
    match code {
        "assistant_busy" => "Todavía estoy respondiendo lo anterior. Dame un momento.",
        "assistant_off" => "Falta configurar tu Banker en Keel, en Ajustes.",
        "assistant_limit" => "Llegaste al tope del mes que pusiste en Keel.",
        "assistant_key_rejected" => {
            "Tu proveedor no aceptó la clave. Revísala en Keel, en los ajustes del Banker."
        }
        "assistant_no_credit" => "La cuenta de tu proveedor no tiene saldo disponible.",
        "assistant_model_not_found" => "Tu proveedor no encuentra el modelo elegido en Keel.",
        "assistant_no_photos" => "El modelo elegido no entiende fotos. Escríbemelo.",
        "assistant_no_voice" => {
            "No puedo escuchar notas de voz con lo que configuraste. Escríbemelo."
        }
        "assistant_refused" => "El modelo no quiso responder eso. Prueba a decirlo de otra forma.",
        "assistant_unavailable" => "Tu proveedor no respondió. Envíamelo de nuevo en un momento.",
        "nothing_heard" => "No entendí nada en el audio. Grábalo de nuevo.",
        "file_not_supported" | "invalid_data" => {
            "Solo entiendo texto, hasta 4 fotos y una nota de voz, de menos de 20 MB."
        }
        "proposal_expired" => "Esa propuesta venció. Vuelve a pedírmela.",
        "proposal_closed" | "proposal_not_found" => "Esa propuesta ya se resolvió.",
        "transaction_changed" => {
            "Ese movimiento cambió en Keel después. Pídeme la corrección de nuevo o hazla en Keel."
        }
        "transaction_not_found" => "Ese movimiento ya no existe en Keel.",
        "amount_not_positive" => "No entendí el monto. Escríbelo como 25.000 o 12,50.",
        "invalid_date" | "date_out_of_range" => "No entendí la fecha. Escríbela como 2026-12-24.",
        "future_date" => "Esa fecha todavía no llega.",
        "same_account" => "Las dos cuentas son la misma.",
        "missing_target_amount" => {
            "Son de distinta moneda: edítalo en Keel para escribir cuánto llegó."
        }
        "text_too_long" => "Es demasiado largo. Envíamelo por partes.",
        "discord_unavailable" => "No pude descargar el archivo de Discord. Envíalo de nuevo.",
        _ => "Algo falló y no guardé nada. Intenta de nuevo o hazlo en Keel.",
    }
}
