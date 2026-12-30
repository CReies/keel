use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::{
    Json,
    extract::{Path, Query},
};
use jiff::civil::Date;
use keel_application::{
    Database,
    investments::cdts::{self, CdtEdit, CdtReceipt, CdtRenewal, CdtView, NewCdt},
};
use serde::Deserialize;
#[derive(Deserialize)]
pub struct Version {
    pub version: i64,
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewCdt>) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let currency = d.place.currency;
    let (result, main) = e
        .finances()
        .write(move |c| Ok((cdts::create(c, d, today, now)?, c.region()?.currency)))
        .await?;
    if currency.is_some_and(|currency| currency != main) {
        e.price_wanted.notify_one();
    }
    Ok(Json(result))
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CdtEdit>,
) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |c| cdts::edit(c, id, d, today, now)).await?))
}

pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |c| cdts::delete(c, id, v.version, today, now)).await?))
}

pub async fn receive(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
    JsonBody(d): JsonBody<CdtReceipt>,
) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |c| cdts::receive(c, id, date, d, today, now)).await?))
}

pub async fn forget_payment(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |c| cdts::forget_payment(c, id, date, today, now)).await?))
}

pub async fn close(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CdtReceipt>,
) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |c| cdts::close(c, id, d, today, now)).await?))
}

pub async fn reopen(e: AppState, Path(id): Path<String>) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |c| cdts::reopen(c, id, today, now)).await?))
}

pub async fn renew(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CdtRenewal>,
) -> ApiResult<Json<CdtView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |c| cdts::renew(c, id, d, today, now)).await?))
}
