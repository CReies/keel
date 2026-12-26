use crate::AppState;
use crate::error::ApiResult;
use crate::files::csv;
use axum::{extract::Query, http::header, response::IntoResponse};
use keel_application::Database;
use keel_application::transactions::TransactionFilter;
pub async fn transactions(
    e: AppState,
    Query(f): Query<TransactionFilter>,
) -> ApiResult<impl IntoResponse> {
    let name = format!("keel-movimientos-{}.csv", e.clock.today());
    let csv = e.finances().read(move |s| csv::write(s, &f)).await?;
    let headers = [
        (header::CONTENT_TYPE, "text/csv; charset=utf-8".to_owned()),
        (header::CONTENT_DISPOSITION, format!("attachment; filename=\"{name}\"")),
    ];
    Ok((headers, csv))
}
