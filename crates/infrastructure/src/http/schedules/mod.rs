pub mod occurrences;
#[cfg(not(target_arch = "wasm32"))]
pub mod watch;
use crate::http::JsonBody;
use crate::{AppState, error::ApiResult};
use axum::{
    Json,
    extract::{Path, Query},
};
use keel_application::{
    Database,
    schedules::{
        self, NewSchedule, PriceInput, ScheduleDetail, ScheduleEdit, ScheduleList, StatusInput,
    },
};
use serde::Deserialize;
pub async fn list(e: AppState) -> ApiResult<Json<ScheduleList>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |c| schedules::list(c, today)).await?))
}

pub async fn show(e: AppState, Path(id): Path<String>) -> ApiResult<Json<ScheduleDetail>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |c| schedules::show(c, id, today)).await?))
}
/// Records what is due today and answers with the result.
async fn refreshed(e: AppState, id: String) -> ApiResult<Json<ScheduleDetail>> {
    occurrences::catch_up(&e).await?;
    show(e, Path(id)).await
}

pub async fn create(
    e: AppState,
    JsonBody(d): JsonBody<NewSchedule>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let id = e.finances().write(move |c| schedules::create(c, d, today, now)).await?;
    refreshed(e, id).await
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(ScheduleEdit { version, data: d }): JsonBody<ScheduleEdit>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, edited) = (e.clock.today(), id.clone());
    e.finances().write(move |c| schedules::edit(c, &id, version, d, today)).await?;
    refreshed(e, edited).await
}

pub async fn change_price(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<PriceInput>,
) -> ApiResult<Json<ScheduleDetail>> {
    let edited = id.clone();
    e.finances().write(move |c| schedules::change_price(c, &id, d)).await?;
    refreshed(e, edited).await
}

pub async fn change_status(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<StatusInput>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, now, edited) = (e.clock.today(), e.clock.seconds(), id.clone());
    e.finances().write(move |c| schedules::change_status(c, &id, d, today, now)).await?;
    refreshed(e, edited).await
}
#[derive(Deserialize)]
pub struct Version {
    version: i64,
}

/// Only for one created by mistake: with something recorded it is cancelled instead.
pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    e.finances().write(move |c| schedules::delete(c, &id, v.version)).await?;
    Ok(Json(()))
}
