use crate::{AppState, error::ApiResult};
use axum::Json;
use keel_application::{
    Database,
    goals::{self, GoalList},
};

pub async fn list(e: AppState) -> ApiResult<Json<GoalList>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |s| goals::build(s, today)).await?))
}
