use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::Json;
use keel_application::Database;
use keel_application::look::{self, Look, LookChange};

pub async fn show(e: AppState) -> ApiResult<Json<Look>> {
    Ok(Json(e.finances().read(|s| look::show(s)).await?))
}

pub async fn save(e: AppState, JsonBody(d): JsonBody<LookChange>) -> ApiResult<Json<Look>> {
    let now = e.clock.millis();
    Ok(Json(e.finances().write(move |s| look::save(s, d, now)).await?))
}
