use super::cdts::Version;
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::http::JsonBody;
use axum::{
    Json,
    extract::{Path, Query},
};
use jiff::civil::Date;
use keel_application::{
    Database,
    investments::assets::{
        self, AssetDetail, AssetEdit, AssetPriceInput, NewAsset, OperationInput,
    },
    prices::AssetQuote,
};

pub async fn show(e: AppState, Path(id): Path<String>) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |c| assets::show(c, id, today)).await?))
}

/// Whether the plugin is there is only known by the installation, not by the finances.
#[cfg(not(target_arch = "wasm32"))]
async fn check_plugin(e: &AppState, quote: Option<&AssetQuote>) -> ApiResult<()> {
    match quote {
        Some(quote) if !e.shelf.has_prices(&quote.plugin).await? => {
            Err(ApiError::NotFound(ErrorCode::PluginNotFound))
        }
        _ => Ok(()),
    }
}

/// Inside the browser there are no plugins yet.
#[cfg(target_arch = "wasm32")]
async fn check_plugin(_: &AppState, quote: Option<&AssetQuote>) -> ApiResult<()> {
    quote.map_or(Ok(()), |_| Err(ApiError::NotFound(ErrorCode::PluginNotFound)))
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewAsset>) -> ApiResult<Json<AssetDetail>> {
    check_plugin(&e, d.quote.as_ref()).await?;
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let result = e.finances().write(move |c| assets::create(c, d, today, now)).await?;
    e.price_wanted.notify_one();
    Ok(Json(result))
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<AssetEdit>,
) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    let result = e.finances().write(move |c| assets::edit(c, id, d, today)).await?;
    e.price_wanted.notify_one();
    Ok(Json(result))
}

pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |c| assets::delete(c, id, v.version, today)).await?))
}

pub async fn operate(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<OperationInput>,
) -> ApiResult<Json<AssetDetail>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |c| assets::operate(c, id, d, today, now)).await?))
}

pub async fn delete_operation(
    e: AppState,
    Path((id, operation)): Path<(String, String)>,
    Query(v): Query<Version>,
) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    Ok(Json(
        e.finances()
            .write(move |c| assets::delete_operation(c, id, operation, v.version, today))
            .await?,
    ))
}

pub async fn save_price(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<AssetPriceInput>,
) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |c| assets::save_price(c, id, d, today)).await?))
}

pub async fn delete_price(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    let result = e.finances().write(move |c| assets::delete_price(c, id, date, today)).await?;
    e.price_wanted.notify_one();
    Ok(Json(result))
}
