use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::Json;
use keel_application::Database;
use keel_application::concepts::{self, Memory, MemoryChange};

pub async fn show(e: AppState) -> ApiResult<Json<Memory>> {
    Ok(Json(e.finances().read(|s| s.memory()).await?))
}

/// Keeps what the phone learned and answers everything that is known.
pub async fn learn(e: AppState, JsonBody(m): JsonBody<MemoryChange>) -> ApiResult<Json<Memory>> {
    Ok(Json(e.finances().write(move |s| concepts::learn(s, &m)).await?))
}
