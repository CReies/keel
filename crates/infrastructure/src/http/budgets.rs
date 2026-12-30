use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::{Json, extract::Query};
use jiff::civil::Date;
use keel_application::Database;
use keel_application::budgets::{self, BudgetInput, BudgetMonth};
use serde::Deserialize;

#[derive(Deserialize)]
pub struct MonthQuery {
    /// Any day of the requested month. Without a value, the current month.
    month: Option<Date>,
}

pub async fn show(e: AppState, Query(q): Query<MonthQuery>) -> ApiResult<Json<BudgetMonth>> {
    let today = e.clock.today();
    let month = q.month.unwrap_or(today);
    Ok(Json(e.finances().read(move |s| budgets::month(s, month, today)).await?))
}

pub async fn set(e: AppState, JsonBody(d): JsonBody<BudgetInput>) -> ApiResult<Json<BudgetMonth>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| budgets::set(s, &d, today)).await?))
}
