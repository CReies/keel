//! The personal banker: conversations in which a model looks at the finances and proposes
//! transactions. Only the user, with a button, turns a proposal into a transaction.

mod proposals;
mod provider;
mod services;
mod settings;
use keel_application::assistant::tools;
mod turn;

pub use proposals::{
    ProposalStatus, ProposalView, Similar, cancel, confirm, confirm_one, resolve_cancel, revise,
    undo, undo_one, view,
};
pub use provider::Media;
pub use services::{Services, list_services, save_services};
pub use settings::{KeyState, go_past_limit, save, show, unlock};
pub use tools::{Book, refit};
pub use turn::{answer, receive};

use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::files;
use crate::{AppState, Hub};
use axum::{
    Json,
    extract::{Multipart, Path},
};
use keel_application::input::check_id;
use rusqlite::{Connection, OptionalExtension, params};

use std::collections::HashMap;
use std::time::Duration;

/// Of a request with its photos or its recording.
pub const MAX_SIZE: usize = 25 * 1024 * 1024;

pub use keel_application::assistant::conversations::*;

pub fn check_conversation(c: &Connection, id: &str) -> ApiResult<String> {
    c.prepare_cached("SELECT title FROM conversations WHERE id = ?1")?
        .query_row([id], |f| f.get(0))
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::ConversationNotFound))
}

/// The messages of a conversation, or only those after one.
pub fn read(c: &Connection, id: &str, now: i64) -> ApiResult<Conversation> {
    let title = check_conversation(c, id)?;
    let mut proposals: HashMap<String, Vec<ProposalView>> = HashMap::new();
    for (message, p) in proposals::of_conversation(c, id, now)? {
        proposals.entry(message).or_default().push(p);
    }
    let mut messages: Vec<ChatMessage> = c
        .prepare_cached(
            "SELECT id, role, text, attachment, status, error, created_at
             FROM messages WHERE conversation_id = ?1 ORDER BY seq",
        )?
        .query_map([id], |f| {
            let id: String = f.get(0)?;
            Ok(ChatMessage {
                role: if f.get_ref(1)?.as_str()? == "user" {
                    ChatRole::User
                } else {
                    ChatRole::Assistant
                },
                text: f.get(2)?,
                attachment: match f.get_ref(3)?.as_str_or_null()? {
                    Some("photo") => Some(Attachment::Photo),
                    Some(_) => Some(Attachment::Voice),
                    None => None,
                },
                status: match f.get_ref(4)?.as_str()? {
                    "pending" => MessageStatus::Pending,
                    "failed" => MessageStatus::Failed,
                    _ => MessageStatus::Done,
                },
                error: f.get::<_, Option<String>>(5)?.and_then(|t| serde_json::from_str(&t).ok()),
                created_at: f.get(6)?,
                files: vec![],
                proposals: proposals.remove(&id).unwrap_or_default(),
                id,
            })
        })?
        .collect::<Result<_, _>>()?;
    for m in messages.iter_mut().filter(|m| m.attachment.is_some()) {
        m.files = files::of(c, files::Owner::Message, &m.id)?;
    }
    Ok(Conversation { id: id.to_owned(), title, messages })
}

pub async fn list(e: AppState) -> ApiResult<Json<Vec<ConversationSummary>>> {
    e.db.read(|c| {
        let mut s = c.prepare_cached(
            "SELECT id, title, updated_at FROM conversations ORDER BY updated_at DESC, id DESC",
        )?;
        let list = s.query_map([], |f| {
            Ok(ConversationSummary { id: f.get(0)?, title: f.get(1)?, updated_at: f.get(2)? })
        })?;
        Ok(Json(list.collect::<Result<_, _>>()?))
    })
    .await
}

pub async fn show_conversation(
    e: AppState,
    Path(id): Path<String>,
) -> ApiResult<Json<Conversation>> {
    let now = e.clock.seconds();
    e.db.read(move |c| Ok(Json(read(c, &id, now)?))).await
}

/// What was confirmed stays: only what was said is deleted.
pub async fn delete(e: AppState, Path(id): Path<String>) -> ApiResult<Json<()>> {
    e.db.write(move |c| {
        check_conversation(c, &id)?;
        c.execute("DELETE FROM conversations WHERE id = ?1", [id])?;
        Ok(Json(()))
    })
    .await
}

/// Receives a message and answers at once. The reply appears in the conversation when it is ready,
/// even if the device that asked is no longer there.
pub async fn send(
    e: AppState,
    Path(conversation): Path<String>,
    form: Multipart,
) -> ApiResult<Json<Conversation>> {
    let mut m = read_form(form).await?;
    m.id = check_id(&m.id)?;
    m.conversation_id = check_id(&conversation)?;
    let id = m.conversation_id.clone();
    if let Some(m) = receive(&e, m).await? {
        let e = e.clone();
        tokio::spawn(async move { answer(&e, m).await });
    }
    show_conversation(e, Path(id)).await
}

async fn read_form(mut form: Multipart) -> ApiResult<Incoming> {
    let failed = |_| ApiError::Invalid(ErrorCode::UploadFailed);
    let unknown = || ApiError::Invalid(ErrorCode::FileNotSupported);
    let mut m = Incoming::default();
    while let Some(field) = form.next_field().await.map_err(failed)? {
        let name = field.name().unwrap_or_default().to_owned();
        match name.as_str() {
            "id" => m.id = field.text().await.map_err(failed)?,
            "text" => m.text = field.text().await.map_err(failed)?,
            "seconds" => m.seconds = field.text().await.map_err(failed)?.parse().ok(),
            "photo" => {
                let bytes = field.bytes().await.map_err(failed)?.to_vec();
                m.photos.push(Media::image(bytes).ok_or_else(unknown)?);
            }
            "voice" => {
                let bytes = field.bytes().await.map_err(failed)?.to_vec();
                m.voice = Some(Media::audio(bytes).ok_or_else(unknown)?);
            }
            _ => {}
        }
    }
    Ok(m)
}

/// Marks what was left halfway when Keel stopped. Only when a database is opened.
pub async fn mark_interrupted(e: &AppState) -> ApiResult<()> {
    e.db.write(|c| {
        let error = error_text(&ApiError::Invalid(ErrorCode::AssistantInterrupted));
        c.execute(
            "UPDATE messages SET status = 'failed', error = ?1 WHERE status = 'pending'",
            [error],
        )?;
        Ok(())
    })
    .await
}

/// Forgets the old conversations of whoever asked for it.
pub async fn watch(h: Hub) {
    loop {
        for e in h.people().await {
            if let Err(x) = forget_old(&e).await {
                tracing::error!(error = ?x, "the old conversations could not be deleted");
            }
        }
        tokio::time::sleep(Duration::from_secs(60 * 60)).await;
    }
}

pub async fn forget_old(e: &AppState) -> ApiResult<usize> {
    let now = e.clock.seconds();
    e.db.write(move |c| {
        let Some(days) = settings::keep_days(c)? else { return Ok(0) };
        let limit = now - i64::from(days) * 86_400;
        Ok(c.execute("DELETE FROM conversations WHERE updated_at < ?1", params![limit])?)
    })
    .await
}

/// The code of an error, as the API would answer it.
fn error_text(e: &ApiError) -> String {
    let code = match e {
        ApiError::Invalid(c)
        | ApiError::Forbidden(c)
        | ApiError::NotFound(c)
        | ApiError::Conflict(c) => c,
        ApiError::NoSession | ApiError::TooManyAttempts(_) | ApiError::Internal(_) => {
            &ErrorCode::Internal
        }
    };
    serde_json::to_string(code).unwrap_or_default()
}
