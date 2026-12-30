#[cfg(not(target_arch = "wasm32"))]
pub mod assets;
pub mod cdts;
use crate::{AppState, error::ApiResult};
use axum::Json;
use keel_application::{
    Database,
    investments::{Portfolio, portfolio},
};
pub async fn list(e: AppState) -> ApiResult<Json<Portfolio>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |c| portfolio(c, today)).await?))
}
