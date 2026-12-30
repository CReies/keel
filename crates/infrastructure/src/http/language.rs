use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::Json;
use keel_application::Database;
use keel_application::language::{self, Language, LanguageChoice};
use serde::Deserialize;

#[derive(Deserialize)]
pub struct Chosen {
    language: Language,
}

pub async fn show(e: AppState) -> ApiResult<Json<LanguageChoice>> {
    Ok(Json(e.finances().read(|s| language::show(s)).await?))
}

pub async fn save(e: AppState, JsonBody(d): JsonBody<Chosen>) -> ApiResult<Json<LanguageChoice>> {
    Ok(Json(e.finances().write(move |s| language::save(s, d.language)).await?))
}
