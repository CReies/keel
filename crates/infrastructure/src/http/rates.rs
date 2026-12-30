use crate::{AppState, error::ApiResult, http::JsonBody};
use axum::{Json, extract::Query};
use jiff::civil::Date;
use keel_application::{
    Database,
    prices::{self, ExchangeRate, ExchangeRateInput},
};
use serde::Deserialize;

#[derive(Deserialize)]
pub struct RateQuery {
    date: Option<Date>,
}

pub async fn rates(e: AppState, Query(q): Query<RateQuery>) -> ApiResult<Json<Vec<ExchangeRate>>> {
    let date = q.date.unwrap_or(e.clock.today());
    Ok(Json(e.finances().read(move |s| prices::all_rates(s, date)).await?))
}

pub async fn save_rate(
    e: AppState,
    JsonBody(d): JsonBody<ExchangeRateInput>,
) -> ApiResult<Json<Vec<ExchangeRate>>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| prices::save_rate(s, d, today)).await?))
}
