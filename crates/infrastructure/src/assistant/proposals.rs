use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
pub(crate) use crate::sqlite::proposals::{all, of_conversation, save, set_status, similar};
pub use crate::sqlite::proposals::{revise, view};
use axum::{Json, extract::Path};
use keel_application::assistant::decisions;
pub use keel_application::assistant::proposals::*;
use keel_application::input::check_id;
use keel_application::transactions::{Transaction, TransactionInput};
use rusqlite::Connection;

fn note(c: &Connection, e: &AppState, action: &str) -> ApiResult<()> {
    super::turn::record(c, e, action, "", Default::default(), 0, 0)
}

pub fn confirm_one(
    c: &Connection,
    e: &AppState,
    id: &str,
    edited: Option<TransactionInput>,
) -> ApiResult<Transaction> {
    let (saved, action) = decisions::confirm_one(&Sqlite(c), e.clock.seconds(), id, edited)?;
    if let Some(action) = action {
        note(c, e, action)?;
    }
    Ok(saved)
}
pub fn resolve_cancel(c: &Connection, e: &AppState, id: &str) -> ApiResult<()> {
    if decisions::cancel(&Sqlite(c), id, e.clock.seconds())? {
        note(c, e, "cancel")?;
    }
    Ok(())
}
pub fn undo_one(c: &Connection, e: &AppState, id: &str) -> ApiResult<()> {
    if decisions::undo_one(&Sqlite(c), id, e.clock.seconds())? {
        note(c, e, "undo")?;
    }
    Ok(())
}
/// The body is what the user corrected in the form. Without it, what was proposed.
pub async fn confirm(
    e: AppState,
    Path(id): Path<String>,
    body: axum::body::Bytes,
) -> ApiResult<Json<Transaction>> {
    let id = check_id(&id)?;
    let edited = if body.is_empty() {
        None
    } else {
        let d = serde_json::from_slice(&body);
        Some(d.map_err(|_| ApiError::Invalid(ErrorCode::InvalidData))?)
    };
    e.db.clone().write(move |c| Ok(Json(confirm_one(c, &e, &id, edited)?))).await
}

pub async fn cancel(e: AppState, Path(id): Path<String>) -> ApiResult<Json<()>> {
    e.db.clone().write(move |c| Ok(Json(resolve_cancel(c, &e, &id)?))).await
}

pub async fn undo(e: AppState, Path(id): Path<String>) -> ApiResult<Json<()>> {
    e.db.clone().write(move |c| Ok(Json(undo_one(c, &e, &id)?))).await
}
