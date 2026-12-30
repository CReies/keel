use crate::AppState;
use crate::http::JsonBody;
use axum::{
    Json,
    extract::{Path, Query},
};

use crate::error::ApiResult;
use keel_application::{
    Database,
    loans::{self, Loan, LoanEdit, LoanInterestInput, LoanPaymentInput, NewLoan},
};
use serde::Deserialize;

pub async fn list(e: AppState) -> ApiResult<Json<Vec<Loan>>> {
    let today = e.clock.today();

    Ok(Json(e.finances().read(move |s| loans::all(s, today)).await?))
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewLoan>) -> ApiResult<Json<Loan>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |s| loans::create(s, d, today, now)).await?))
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<LoanEdit>,
) -> ApiResult<Json<Loan>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| loans::edit(s, &id, d, today)).await?))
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
    let (today, now) = (e.clock.today(), e.clock.seconds());

    e.finances().write(move |s| loans::delete(s, &id, v.version, today, now)).await?;
    Ok(Json(()))
}

pub async fn pay(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<LoanPaymentInput>,
) -> ApiResult<Json<Loan>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |s| loans::pay(s, &id, d, today, now)).await?))
}

pub async fn set_interest(
    e: AppState,
    Path((id, tx)): Path<(String, String)>,
    JsonBody(d): JsonBody<LoanInterestInput>,
) -> ApiResult<Json<Loan>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |s| loans::set_interest(s, &id, &tx, d, today, now)).await?))
}

pub async fn forget(e: AppState, Path((id, tx)): Path<(String, String)>) -> ApiResult<Json<Loan>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |s| loans::forget(s, &id, &tx, today, now)).await?))
}
