use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::{Json, extract::Query};
use keel_application::Database;
use keel_application::region::{self, DeviceQuery, Region, RegionOptions, RegionView};

pub async fn show(e: AppState) -> ApiResult<Json<RegionView>> {
    Ok(Json(e.finances().read(|s| region::show(s)).await?))
}

pub async fn options(_: AppState, Query(device): Query<DeviceQuery>) -> Json<RegionOptions> {
    Json(region::options(&device))
}

pub async fn save(e: AppState, JsonBody(d): JsonBody<Region>) -> ApiResult<Json<RegionView>> {
    let saved = e.finances().write(move |s| region::save(s, d)).await?;
    e.clock.move_to(&saved.region.zone);
    // Another main currency needs other rates.
    e.price_wanted.notify_one();
    Ok(Json(saved))
}
