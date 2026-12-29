//! What is said to the bot and what it answers.

use super::api::Api;
use super::view;
use crate::assistant::{self, Book, Incoming, Media};
use crate::chats::explain::{code_of, explain, explain_code};
use crate::chats::links::{self, Who};
use crate::chats::{Service, talk};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::{AppState, Hub};
use keel_application::chats::{self, Action};
use keel_application::language::Language;
use keel_application::transactions;
use serde_json::{Value, json};
use std::time::Duration;
use tokio::sync::mpsc;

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
    for part in talk::split(content, 1900) {
        say(api, channel, view::text(&part)).await;
    }
}

type Said = (Api, String, Value);
pub type Lines = talk::Lines<Said>;

pub async fn on_message(h: &Hub, lines: &mut Lines, api: Api, m: Value) {
    // It goes in the address of the answer.
    let digits = |t: &&str| !t.is_empty() && t.bytes().all(|b| b.is_ascii_digit());
    let Some(channel) = m["channel_id"].as_str().filter(digits).map(str::to_owned) else { return };
    let author = &m["author"];
    let account = author["id"].as_str().unwrap_or_default();
    let name = author["global_name"].as_str().or(author["username"].as_str()).unwrap_or("Discord");
    let text = m["content"].as_str().unwrap_or_default();
    match links::who(h, Service::Discord, account, name, text).await {
        Ok(Who::Known(e)) => {
            let user = e.user.clone();
            lines.send(&user, (api, channel, m), |next| attend(h.clone(), *e, next));
        }
        Ok(Who::Met(language)) => say_text(&api, &channel, language.say(talk::WELCOME)).await,
        Ok(Who::Unknown { waiting: true }) => say_text(&api, &channel, talk::ASK_FOR_CODE).await,
        Ok(Who::Unknown { waiting: false }) => {}
        Err(x) => failed(&api, &channel, Language::default(), &x).await,
    }
}

fn attend(h: Hub, e: AppState, mut next: mpsc::Receiver<Said>) {
    tokio::spawn(async move {
        while let Some((api, channel, m)) = next.recv().await {
            if let Err(x) = answer(&h, &e, &api, &channel, &m).await {
                failed(&api, &channel, links::language_of(&e).await, &x).await;
            }
        }
    });
}

async fn failed(api: &Api, channel: &str, language: Language, x: &ApiError) {
    if let ApiError::Internal(detail) = x {
        tracing::error!(%detail, "a Discord message could not be answered");
    }
    let body = match code_of(x) {
        Some(ErrorCode::AssistantLimit) => view::limit_reached(language),
        code => view::text(explain(language, code)),
    };
    say(api, channel, body).await;
}

async fn answer(h: &Hub, e: &AppState, api: &Api, channel: &str, m: &Value) -> ApiResult<()> {
    let content = m["content"].as_str().unwrap_or_default().trim().to_owned();
    if chats::starts_conversation(&content) {
        links::set_conversation(h, Service::Discord, e, None).await?;
        say_text(api, channel, links::language_of(e).await.say(talk::NEW)).await;
        return Ok(());
    }

    let writing = typing(api, channel);
    let done = reply(h, e, api, channel, m, content).await;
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

async fn reply(
    h: &Hub,
    e: &AppState,
    api: &Api,
    channel: &str,
    m: &Value,
    text: String,
) -> ApiResult<()> {
    let mut message = Incoming {
        id: talk::message_id(Service::Discord, m["id"].as_str().unwrap_or_default()),
        text,
        ..Incoming::default()
    };
    for a in m["attachments"].as_array().into_iter().flatten() {
        let unknown = || ApiError::Invalid(ErrorCode::FileNotSupported);
        let kind = a["content_type"].as_str().unwrap_or_default();
        let sound = chats::check_attachment(kind, a["size"].as_u64().unwrap_or(0))?;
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
    let Some(a) = talk::answer(h, Service::Discord, e, message).await? else { return Ok(()) };
    if let Some(heard) = a.heard {
        say_text(api, channel, &a.book.language.say_with("Entendí: «{}»", &heard)).await;
    }
    if let Some(code) = a.failure {
        say_text(api, channel, explain_code(a.book.language, &code)).await;
    }
    for (text, proposals) in &a.said {
        say_text(api, channel, text).await;
        for p in proposals {
            say(api, channel, view::card(&a.book, p)).await;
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
            private(explain(spoken(d), code_of(&x)))
        }
    };
    if let Err(x) = api.call(format!("/interactions/{id}/{token}/callback"), Some(answer)).await {
        tracing::warn!(error = ?x, "the answer to a button did not reach Discord");
    }
}

/// Only for the one who pressed the button.
/// The language of their Discord, that comes with each button.
fn spoken(d: &Value) -> Language {
    d["locale"].as_str().and_then(Language::of_tag).unwrap_or_default()
}

fn private(content: &str) -> Value {
    json!({ "type": 4, "data": { "content": content, "flags": 64, "allowed_mentions": { "parse": [] } } })
}

async fn interact(h: &Hub, d: &Value) -> ApiResult<Value> {
    let user = d["user"]["id"].as_str().or(d["member"]["user"]["id"].as_str()).unwrap_or_default();
    // The proposal is looked for only among those of this person.
    let Some(e) = &links::owner_of(h, Service::Discord, user).await? else {
        return Ok(private(spoken(d).say(talk::PRIVATE)));
    };
    let action = d["data"]["custom_id"].as_str().unwrap_or_default();
    if action == talk::UNLOCK {
        talk::go_on(e).await?;
        return Ok(private(links::language_of(e).await.say(talk::GO_ON)));
    }
    let (action, id) = chats::proposal_action(action)?;
    if action == Action::Revise {
        revise(e, &id, &d["data"]).await?;
    }
    let state = e.clone();
    e.db.write(move |c| {
        let (book, p) = talk::press(c, &state, &action, &id)?;
        if action == Action::Edit && p.status == assistant::ProposalStatus::Open {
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
