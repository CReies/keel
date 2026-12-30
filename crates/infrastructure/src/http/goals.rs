use crate::http::JsonBody;
use crate::{AppState, error::ApiResult};
use axum::Json;
use axum::extract::{Path, Query};
use keel_application::goals::{Goal, GoalClosingInput, GoalEdit, GoalSharesInput, NewGoal};
use keel_application::{
    Database,
    goals::{self, GoalList},
};
use serde::Deserialize;

pub async fn list(e: AppState) -> ApiResult<Json<GoalList>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |s| goals::build(s, today)).await?))
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewGoal>) -> ApiResult<Json<Goal>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |s| goals::create(s, d, today, now)).await?))
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<GoalEdit>,
) -> ApiResult<Json<Goal>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| goals::edit(s, &id, d, today)).await?))
}

pub async fn share_out(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<GoalSharesInput>,
) -> ApiResult<Json<Goal>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| goals::share_out(s, &id, d, today)).await?))
}

pub async fn close(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<GoalClosingInput>,
) -> ApiResult<Json<Goal>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |s| goals::close(s, &id, d, today, now)).await?))
}

pub async fn reopen(e: AppState, Path(id): Path<String>) -> ApiResult<Json<Goal>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |s| goals::reopen(s, &id, today, now)).await?))
}

#[derive(Deserialize)]
pub struct Version {
    version: i64,
}
pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    e.finances().write(move |s| goals::delete(s, &id, v.version)).await?;
    Ok(Json(()))
}
