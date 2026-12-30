use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::{
    Json,
    extract::{Path, Query},
};
use keel_application::Database;
use keel_application::accounts;
use keel_application::reconciliation::{self, NewClosing, Reconciliation, ReconciliationQuery};

pub async fn show(
    e: AppState,
    Path(id): Path<String>,
    Query(q): Query<ReconciliationQuery>,
) -> ApiResult<Json<Reconciliation>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |s| reconciliation::show(s, &id, q, today)).await?))
}

pub async fn close(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<NewClosing>,
) -> ApiResult<Json<accounts::Account>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    Ok(Json(e.finances().write(move |s| reconciliation::close(s, &id, d, today, now)).await?))
}

pub async fn reopen(
    e: AppState,
    Path((id, date)): Path<(String, String)>,
) -> ApiResult<Json<accounts::Account>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| reconciliation::reopen(s, &id, &date, today)).await?))
}
