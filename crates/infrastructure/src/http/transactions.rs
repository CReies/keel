use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::Json;
use axum::extract::{Path, Query};
use keel_application::Database;
use keel_application::input::check_id;
use keel_application::transactions::{
    self, Batch, BatchChange, BatchResult, RestoreInput, Suggestions, Transaction, TransactionEdit,
    TransactionFilter, TransactionInput, TransactionPage, TransactionRef,
};
use serde::Deserialize;

pub async fn list(
    e: AppState,
    Query(f): Query<TransactionFilter>,
) -> ApiResult<Json<TransactionPage>> {
    Ok(Json(e.finances().read(move |s| transactions::list(s, &f)).await?))
}

pub async fn show(e: AppState, Path(id): Path<String>) -> ApiResult<Json<Transaction>> {
    let id = check_id(&id)?;
    Ok(Json(e.finances().read(move |s| transactions::find(s, &id)).await?))
}

pub async fn create(
    e: AppState,
    JsonBody(d): JsonBody<TransactionInput>,
) -> ApiResult<Json<Transaction>> {
    let now = e.clock.seconds();
    Ok(Json(e.finances().write(move |s| transactions::create(s, d, now)).await?))
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(TransactionEdit { version, data }): JsonBody<TransactionEdit>,
) -> ApiResult<Json<Transaction>> {
    let d = TransactionInput { id: check_id(&id)?, ..data };
    let now = e.clock.seconds();
    Ok(Json(e.finances().write(move |s| transactions::edit(s, &d, version, now)).await?))
}

#[derive(Deserialize)]
pub struct Version {
    version: i64,
}

pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(Version { version }): Query<Version>,
) -> ApiResult<Json<BatchResult>> {
    let transactions = vec![TransactionRef { id, version }];
    batch(e, JsonBody(Batch { transactions, change: BatchChange::Delete })).await
}

pub async fn batch(e: AppState, JsonBody(d): JsonBody<Batch>) -> ApiResult<Json<BatchResult>> {
    let now = e.clock.seconds();
    Ok(Json(e.finances().write(move |s| transactions::apply_batch(s, &d, now)).await?))
}

pub async fn restore(
    e: AppState,
    JsonBody(d): JsonBody<RestoreInput>,
) -> ApiResult<Json<BatchResult>> {
    let now = e.clock.seconds();
    Ok(Json(e.finances().write(move |s| transactions::restore(s, &d, now)).await?))
}

pub async fn suggestions(e: AppState) -> ApiResult<Json<Suggestions>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |s| transactions::suggestions(s, today)).await?))
}
