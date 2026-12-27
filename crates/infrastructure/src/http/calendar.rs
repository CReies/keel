use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use axum::{Json, extract::Query};
use jiff::{ToSpan, civil::Date};
use keel_application::{
    Database,
    calendar::{Calendar, build},
};
use serde::Deserialize;
#[derive(Deserialize)]
pub struct Range {
    from: Date,
    to: Date,
}
pub async fn show(e: AppState, Query(r): Query<Range>) -> ApiResult<Json<Calendar>> {
    let today = e.clock.today();
    if r.to < r.from || r.to > r.from.saturating_add(400.days()) {
        return Err(ApiError::Invalid(ErrorCode::InvalidDate));
    }
    Ok(Json(e.finances().read(move |c| build(c, r.from, r.to, today)).await?))
}
