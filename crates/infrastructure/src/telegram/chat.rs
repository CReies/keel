//! What is said to the bot and what it answers.

use super::api::Api;
use super::view;
use crate::assistant::{Incoming, Media};
use crate::chats::explain::{code_of, explain, explain_code};
use crate::chats::links::{self, Who};
use crate::chats::{Service, talk};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::{AppState, Hub};
use keel_application::chats;
use serde_json::{Value, json};
use std::time::Duration;
use tokio::sync::mpsc;
use tokio::time::{sleep, timeout};

const HERE: Service = Service::Telegram;
/// The photos of an album come one by one.
const ALBUM: Duration = Duration::from_secs(1);

type Said = (Api, i64, Value);
pub type Lines = talk::Lines<Said>;

/// The chat, if only one person is in it.
fn private_chat(chat: &Value) -> Option<i64> {
    chat["id"].as_i64().filter(|_| chat["type"] == "private")
}

/// Who writes or presses, if it is a person.
fn person(from: &Value) -> Option<String> {
    from["id"].as_i64().filter(|_| from["is_bot"] != true).map(|id| id.to_string())
}

fn text_of(m: &Value) -> &str {
    m["text"].as_str().or(m["caption"].as_str()).unwrap_or_default().trim()
}

async fn say(api: &Api, chat: i64, mut body: Value) {
    body["chat_id"] = chat.into();
    if api.call("sendMessage", body).await.is_err() {
        tracing::warn!("an answer did not reach Telegram");
    }
}

async fn say_text(api: &Api, chat: i64, content: &str) {
    for part in talk::split(content, view::SIZE).iter().filter(|p| !p.trim().is_empty()) {
        say(api, chat, view::text(part)).await;
    }
}

pub async fn on_message(h: &Hub, lines: &mut Lines, api: Api, m: Value) {
    let (Some(chat), Some(account)) = (private_chat(&m["chat"]), person(&m["from"])) else {
        return;
    };
    let name = m["from"]["first_name"].as_str().or(m["from"]["username"].as_str());
    match links::who(h, HERE, &account, name.unwrap_or("Telegram"), text_of(&m)).await {
        // What Telegram writes when a chat is opened is not for the model.
        Ok(Who::Known(_)) if text_of(&m).starts_with("/start") => {
            say_text(&api, chat, talk::WELCOME).await;
        }
        Ok(Who::Known(e)) => {
            let user = e.user.clone();
            lines.send(&user, (api, chat, m), |next| attend(h.clone(), *e, next));
        }
        Ok(Who::Met) => say_text(&api, chat, talk::WELCOME).await,
        Ok(Who::Unknown { waiting: true }) => say_text(&api, chat, talk::ASK_FOR_CODE).await,
        Ok(Who::Unknown { waiting: false }) => {}
        Err(x) => failed(&api, chat, &x).await,
    }
}

/// A message with the ones that belong to its album. The first one that does not is `held`.
async fn album(m: Value, next: &mut mpsc::Receiver<Said>, held: &mut Option<Said>) -> Vec<Value> {
    let album = m["media_group_id"].clone();
    let mut parts = vec![m];
    if album.is_null() {
        return parts;
    }
    while let Ok(Some(other)) = timeout(ALBUM, next.recv()).await {
        if other.2["media_group_id"] != album {
            *held = Some(other);
            break;
        }
        parts.push(other.2);
    }
    parts
}

fn attend(h: Hub, e: AppState, mut next: mpsc::Receiver<Said>) {
    tokio::spawn(async move {
        let mut held = None;
        loop {
            let first = match held.take() {
                Some(first) => Some(first),
                None => next.recv().await,
            };
            let Some((api, chat, m)) = first else { return };
            let parts = album(m, &mut next, &mut held).await;
            if let Err(x) = answer(&h, &e, &api, chat, &parts).await {
                failed(&api, chat, &x).await;
            }
        }
    });
}

async fn failed(api: &Api, chat: i64, x: &ApiError) {
    if let ApiError::Internal(detail) = x {
        tracing::error!(%detail, "a Telegram message could not be answered");
    }
    let body = match code_of(x) {
        Some(ErrorCode::AssistantLimit) => view::limit_reached(),
        code => view::text(explain(code)),
    };
    say(api, chat, body).await;
}

/// It says that it is writing until it is stopped.
fn typing(api: &Api, chat: i64) -> tokio::task::JoinHandle<()> {
    let api = api.clone();
    tokio::spawn(async move {
        let body = json!({ "chat_id": chat, "action": "typing" });
        while api.call("sendChatAction", body.clone()).await.is_ok() {
            sleep(Duration::from_secs(4)).await;
        }
    })
}

async fn answer(h: &Hub, e: &AppState, api: &Api, chat: i64, parts: &[Value]) -> ApiResult<()> {
    let texts: Vec<_> = parts.iter().map(text_of).filter(|t| !t.is_empty()).collect();
    let text = texts.join("\n");
    if chats::starts_conversation(&text) {
        links::set_conversation(h, HERE, e, None).await?;
        say_text(api, chat, talk::NEW).await;
        return Ok(());
    }
    let writing = typing(api, chat);
    let done = reply(h, e, api, chat, parts, text).await;
    writing.abort();
    done
}

/// The file of a message and what kind it is. The last photo is the largest one.
fn file_of(m: &Value) -> Option<(&Value, &str)> {
    if let Some(photo) = m["photo"].as_array().and_then(|sizes| sizes.last()) {
        return Some((photo, "image/jpeg"));
    }
    let kinds = [("voice", "audio/ogg"), ("audio", "audio/mpeg"), ("document", "")];
    kinds
        .into_iter()
        .find(|(field, _)| m[*field].is_object())
        .map(|(field, usual)| (&m[field], m[field]["mime_type"].as_str().unwrap_or(usual)))
}

async fn reply(
    h: &Hub,
    e: &AppState,
    api: &Api,
    chat: i64,
    parts: &[Value],
    text: String,
) -> ApiResult<()> {
    let unknown = || ApiError::Invalid(ErrorCode::FileNotSupported);
    // Each bot counts the messages of a chat on its own.
    let number = parts[0]["message_id"].as_i64().unwrap_or_default();
    let id = talk::message_id(HERE, &format!("{}:{chat}:{number}", api.id()));
    let mut message = Incoming { id, text, ..Incoming::default() };
    for m in parts {
        let Some((file, kind)) = file_of(m) else {
            // Without text either, it is something like a sticker or a place.
            if text_of(m).is_empty() {
                return Err(unknown());
            }
            continue;
        };
        let size = file["file_size"].as_u64().unwrap_or(0);
        let sound = chats::check_attachment(kind, size)?;
        let bytes = api.download(file["file_id"].as_str().unwrap_or_default()).await?;
        let bytes = bytes.ok_or_else(unknown)?;
        if sound {
            message.voice = Some(Media::audio(bytes).ok_or_else(unknown)?);
            message.seconds = file["duration"].as_i64();
        } else {
            message.photos.push(Media::image(bytes).ok_or_else(unknown)?);
        }
    }

    let Some(a) = talk::answer(h, HERE, e, message).await? else { return Ok(()) };
    if let Some(heard) = a.heard {
        say_text(api, chat, &format!("Entendí: «{heard}»")).await;
    }
    if let Some(code) = a.failure {
        say_text(api, chat, explain_code(&code)).await;
    }
    for (text, proposals) in &a.said {
        say_text(api, chat, text).await;
        for p in proposals {
            say(api, chat, view::card(&a.book, p)).await;
        }
    }
    Ok(())
}

pub async fn on_button(h: &Hub, api: &Api, q: &Value) {
    let Some(id) = q["id"].as_str() else { return };
    let notice = match press(h, api, q).await {
        Ok(notice) => notice,
        Err(x) => {
            if let ApiError::Internal(detail) = &x {
                tracing::error!(%detail, "a Telegram button could not be answered");
            }
            Some(explain(code_of(&x)))
        }
    };
    // Until it is answered, the button seems to be waiting.
    let mut body = json!({ "callback_query_id": id });
    if let Some(notice) = notice {
        body["text"] = notice.into();
        body["show_alert"] = true.into();
    }
    if api.call("answerCallbackQuery", body).await.is_err() {
        tracing::warn!("the answer to a button did not reach Telegram");
    }
}

/// What has to be told apart from how the message ends up, if anything.
async fn press(h: &Hub, api: &Api, q: &Value) -> ApiResult<Option<&'static str>> {
    let (Some(chat), Some(account)) = (private_chat(&q["message"]["chat"]), person(&q["from"]))
    else {
        return Ok(Some(talk::PRIVATE));
    };
    // The proposal is looked for only among those of this person.
    let Some(e) = links::owner_of(h, HERE, &account).await? else {
        return Ok(Some(talk::PRIVATE));
    };
    let data = q["data"].as_str().unwrap_or_default();
    if data == talk::UNLOCK {
        talk::go_on(&e).await?;
        return Ok(Some(talk::GO_ON));
    }
    let (action, id) = chats::proposal_action(data)?;
    let state = e.clone();
    let mut card =
        e.db.write(move |c| {
            let (book, p) = talk::press(c, &state, &action, &id)?;
            Ok(view::card(&book, &p))
        })
        .await?;
    // The message of the button is redrawn with what happened.
    card["chat_id"] = chat.into();
    card["message_id"] = q["message"]["message_id"].clone();
    if api.call("editMessageText", card).await.is_err() {
        tracing::warn!("a proposal could not be redrawn in Telegram");
    }
    Ok(None)
}
