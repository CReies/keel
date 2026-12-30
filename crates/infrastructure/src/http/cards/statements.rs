use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::{Json, extract::Path};
use jiff::civil::Date;
use keel_application::{
    Database,
    cards::{
        CardView,
        statements::{self, StatementInput},
    },
};
pub async fn put(
    e: AppState,
    Path((id, cutoff)): Path<(String, Date)>,
    JsonBody(d): JsonBody<StatementInput>,
) -> ApiResult<Json<CardView>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |c| statements::put(c, &id, cutoff, d, today)).await?))
}

pub async fn delete(
    e: AppState,
    Path((id, cutoff)): Path<(String, Date)>,
) -> ApiResult<Json<CardView>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |c| statements::delete(c, &id, cutoff, today)).await?))
}

pub async fn record_costs(
    e: AppState,
    Path((id, cutoff)): Path<(String, Date)>,
) -> ApiResult<Json<CardView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(
        e.finances().write(move |c| statements::record_costs(c, &id, cutoff, today, now)).await?,
    ))
}
