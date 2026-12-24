//! What is said to the bot and what it answers.

use super::api::Api;
use super::{Saved, saved, view};
use crate::AppState;
use crate::assistant::{
    self, Book, ChatRole, Incoming, Media, MessageStatus, confirm_one, resolve_cancel, undo_one,
};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::transactions;
use rusqlite::params;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use std::time::Duration;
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

pub async fn on_message(e: &AppState, api: &Api, m: &Value) {
    // It goes in the address of the answer.
    let digits = |t: &&str| !t.is_empty() && t.bytes().all(|b| b.is_ascii_digit());
    let Some(channel) = m["channel_id"].as_str().filter(digits) else { return };
    if let Err(x) = answer(e, api, channel, m).await {
        if let ApiError::Internal(detail) = &x {
            tracing::error!(%detail, "a Discord message could not be answered");
        }
        let body = match code_of(&x) {
            Some(ErrorCode::AssistantLimit) => view::limit_reached(),
            code => view::text(explain(code)),
        };
        say(api, channel, body).await;
    }
}

async fn answer(e: &AppState, api: &Api, channel: &str, m: &Value) -> ApiResult<()> {
    let now = e.clock.seconds();
    let Some(s) = e.db.read(move |c| saved(c, now)).await? else { return Ok(()) };
    let content = m["content"].as_str().unwrap_or_default().trim().to_owned();
    if s.user_id.as_deref() != m["author"]["id"].as_str() {
        return meet(e, api, channel, m, &s, &content).await;
    }
    let command = content.trim_start_matches('/').to_lowercase();
    if ["nueva", "nuevo", "nueva conversación", "nueva conversacion"].contains(&command.as_str()) {
        e.db.write(
            |c| Ok(c.execute("UPDATE discord SET conversation_id = NULL WHERE id = 1", [])?),
        )
        .await?;
        say_text(api, channel, "Listo, conversación nueva. La anterior sigue en Keel.").await;
        return Ok(());
    }

    let writing = typing(api, channel);
    let done = reply(e, api, channel, m, s, content).await;
    writing.abort();
    done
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

/// Someone it does not know. It only listens to the one who writes the code.
async fn meet(
    e: &AppState,
    api: &Api,
    channel: &str,
    m: &Value,
    s: &Saved,
    content: &str,
) -> ApiResult<()> {
    let Some(code) = &s.code else { return Ok(()) };
    if !content.eq_ignore_ascii_case(code) {
        if s.user_id.is_none() {
            let hint = "Hola. Para empezar, escríbeme el código que aparece en Keel, en los ajustes del Banker.";
            say_text(api, channel, hint).await;
        }
        return Ok(());
    }
    let id = m["author"]["id"].as_str().unwrap_or_default().to_owned();
    let name = m["author"]["global_name"].as_str().or(m["author"]["username"].as_str());
    let name: String = name.unwrap_or("Discord").chars().take(60).collect();
    e.db.write(move |c| {
        c.execute(
            "UPDATE discord SET user_id = ?1, user_name = ?2, code = NULL, code_expires_at = NULL,
               conversation_id = NULL WHERE id = 1",
            [id, name],
        )?;
        Ok(())
    })
    .await?;
    let welcome = "Listo, ya te reconozco y solo te respondo a ti. Cuéntame qué compraste, mándame la foto \
                   del recibo o una nota de voz, o pregúntame por tus finanzas. Escribe «nueva» para \
                   empezar otra conversación.";
    say_text(api, channel, welcome).await;
    Ok(())
}

/// The same message always gets the same identifier: if Discord repeats it, nothing is repeated.
fn message_id(id: &str) -> String {
    let hash = Sha256::digest(format!("discord:{id}"));
    let mut bytes = [0_u8; 16];
    bytes.copy_from_slice(&hash[..16]);
    uuid::Builder::from_custom_bytes(bytes).into_uuid().to_string()
}

async fn reply(
    e: &AppState,
    api: &Api,
    channel: &str,
    m: &Value,
    s: Saved,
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
    let recent =
        e.db.read(move |c| {
            let Some(id) = s.conversation_id else { return Ok(None) };
            let sql = "SELECT 1 FROM conversations WHERE id = ?1 AND updated_at > ?2";
            Ok(c.prepare_cached(sql)?.exists(params![id, now - SILENCE])?.then_some(id))
        })
        .await?;
    let conversation = recent.unwrap_or_else(|| Uuid::now_v7().to_string());
    message.conversation_id.clone_from(&conversation);
    let id = message.id.clone();
    let Some(message) = assistant::receive(e, message).await? else { return Ok(()) };
    let current = conversation.clone();
    e.db.write(move |c| {
        Ok(c.execute("UPDATE discord SET conversation_id = ?1 WHERE id = 1", [current])?)
    })
    .await?;
    assistant::answer(e, message).await;

    let state = e.clone();
    let (talk, book) =
        e.db.read(move |c| {
            let talk = assistant::read(c, &conversation, state.clock.seconds())?;
            Ok((talk, Book::read(c, state.clock.today())?))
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

pub async fn on_interaction(e: &AppState, api: &Api, d: &Value) {
    let plain = |t: &&str| {
        !t.is_empty() && t.bytes().all(|b| b.is_ascii_alphanumeric() || b"-_.".contains(&b))
    };
    let (Some(id), Some(token)) =
        (d["id"].as_str().filter(plain), d["token"].as_str().filter(plain))
    else {
        return;
    };
    let answer = match interact(e, d).await {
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

async fn interact(e: &AppState, d: &Value) -> ApiResult<Value> {
    let user = d["user"]["id"].as_str().or(d["member"]["user"]["id"].as_str()).unwrap_or_default();
    let (user, state) = (user.to_owned(), e.clone());
    let known =
        e.db.read(move |c| Ok(saved(c, state.clock.seconds())?.and_then(|s| s.user_id))).await?;
    if known.is_none_or(|k| k != user) {
        return Ok(private("Este bot es privado."));
    }
    let action = d["data"]["custom_id"].as_str().unwrap_or_default();
    if action == "unlock" {
        let state = e.clone();
        e.db.write(move |c| assistant::go_past_limit(c, &state)).await?;
        return Ok(private("Listo, sigue este mes. Vuelve a enviarme el mensaje."));
    }
    let (action, id) = action.split_once(':').unwrap_or_default();
    let (action, id) = (action.to_owned(), transactions::check_id(id)?);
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
        let book = Book::read(c, state.clock.today())?;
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
            let book = Book::read(c, state.clock.today())?;
            let d = view::apply(&book, &assistant::view(c, &id, now)?.data, &form)?;
            assistant::revise(c, &id, &d, now)?;
            transactions::insert(c, &d, now)?;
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
        "assistant_off" => "Falta configurar el Banker en Keel, en Ajustes.",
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
            "Solo entiendo texto, hasta 4 fotos o una nota de voz de menos de 20 MB."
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
