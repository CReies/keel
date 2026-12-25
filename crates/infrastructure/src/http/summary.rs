use crate::AppState;
use crate::error::ApiResult;
use axum::{Json, extract::Query};
use keel_application::Database;
use keel_application::summary::{self, PeriodQuery, Summary};

pub async fn show(e: AppState, Query(q): Query<PeriodQuery>) -> ApiResult<Json<Summary>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |s| summary::summary(s, &q, today)).await?))
}
