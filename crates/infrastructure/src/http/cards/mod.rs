pub mod statements;
use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::{
    Json,
    extract::{Path, Query},
};
use keel_application::{
    Database,
    cards::{self, CardInput, CardSummary, CardView, SimulationQuery},
};
use keel_domain::cards::Simulation;
pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CardInput>,
) -> ApiResult<Json<CardView>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |c| cards::edit(c, &id, d, today)).await?))
}

pub async fn list(e: AppState) -> ApiResult<Json<Vec<CardSummary>>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |c| cards::all(c, today)).await?))
}

pub async fn show(e: AppState, Path(id): Path<String>) -> ApiResult<Json<CardView>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |c| cards::view(c, &id, today)).await?))
}

pub async fn simulation(
    e: AppState,
    Path(id): Path<String>,
    Query(q): Query<SimulationQuery>,
) -> ApiResult<Json<Simulation>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |c| cards::simulation(c, &id, q, today)).await?))
}
