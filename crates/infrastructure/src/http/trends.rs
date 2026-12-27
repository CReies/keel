use crate::AppState;
use crate::error::ApiResult;
use axum::{Json, extract::Query};
use keel_application::Database;
use keel_application::trends::{self, CurrencyTrend, TrendQuery};
pub async fn show(e: AppState, Query(q): Query<TrendQuery>) -> ApiResult<Json<Vec<CurrencyTrend>>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |s| trends::trends(s, q, today)).await?))
}
