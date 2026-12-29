//! The companions that each person brings. Nobody else sees them, not even the administrator.

use crate::AppState;
use crate::error::ApiResult;
use crate::plugins::companion;
use crate::sqlite::db::in_thread;
use axum::{Json, body::Bytes, extract::Path};
use keel_application::Database;
use keel_application::companions::{self, Companion, CompanionPreview, KeptCompanion};
use keel_application::error::AppError;

async fn open(file: Bytes) -> ApiResult<KeptCompanion> {
    in_thread(move || Ok(companion::open(&file).map_err(AppError::from)?)).await
}

pub async fn list(e: AppState) -> ApiResult<Json<Vec<Companion>>> {
    Ok(Json(e.finances().read(|s| companions::list(s)).await?))
}

pub async fn preview(e: AppState, file: Bytes) -> ApiResult<Json<CompanionPreview>> {
    let new = open(file).await?;
    Ok(Json(e.finances().read(move |s| companions::preview(s, &new)).await?))
}

pub async fn add(e: AppState, file: Bytes) -> ApiResult<Json<Companion>> {
    let (new, now) = (open(file).await?, e.clock.seconds());
    Ok(Json(e.finances().write(move |s| companions::add(s, &new, now)).await?))
}

pub async fn remove(e: AppState, Path(id): Path<String>) -> ApiResult<Json<()>> {
    Ok(Json(e.finances().write(move |s| companions::remove(s, &id)).await?))
}
