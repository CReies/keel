//! What Keel answers wherever it runs, on a server or inside the browser.

use super::{cards, investments};
use crate::error::{ApiError, ErrorCode};
use crate::{files, http, import, schedules, start_over};
use axum::{
    Router,
    extract::DefaultBodyLimit,
    routing::{delete, get, post, put},
};

pub fn finances<S: Clone + Send + Sync + 'static>() -> Router<S> {
    let imports = Router::new()
        .route("/imports", get(import::list))
        .route("/imports/{id}/undo", post(import::undo))
        .route("/imports/statements", post(import::statements::read_statements))
        .route("/imports/csv", post(import::columns::read))
        .route("/imports/investments", post(import::platforms::confirm))
        .route("/imports/investments/preview", post(import::platforms::preview))
        .route("/imports/reading", post(import::reading::confirm))
        .route("/imports/reading/preview", post(import::reading::preview))
        .route("/imports/categories", post(import::cashew::confirm))
        .route("/imports/categories/preview", post(import::cashew::preview))
        .route("/imports/actual", post(import::actual::confirm))
        .route("/imports/actual/preview", post(import::actual::preview))
        .route("/csv-templates/{name}", put(import::columns::save_template))
        .layer(DefaultBodyLimit::max(import::MAX_SIZE));
    let attachments = Router::new()
        .route("/transactions/{id}/files", post(files::attach))
        .layer(DefaultBodyLimit::max(files::MAX_SIZE));
    Router::new()
        .route("/accounts", get(http::accounts::list).post(http::accounts::create))
        .route("/accounts/{id}", put(http::accounts::edit))
        .route("/accounts/{id}/reconciliation", get(http::reconciliation::show))
        .route("/accounts/{id}/closings", post(http::reconciliation::close))
        .route("/accounts/{id}/closings/{date}", delete(http::reconciliation::reopen))
        .route("/assets", post(investments::assets::create))
        .route(
            "/assets/{id}",
            get(investments::assets::show)
                .put(investments::assets::edit)
                .delete(investments::assets::delete),
        )
        .route("/assets/{id}/operations", put(investments::assets::operate))
        .route("/assets/{id}/operations/{operation}", delete(investments::assets::delete_operation))
        .route("/assets/{id}/prices", put(investments::assets::save_price))
        .route("/assets/{id}/prices/{date}", delete(investments::assets::delete_price))
        .route("/budgets", get(http::budgets::show).put(http::budgets::set))
        .route("/calendar", get(http::calendar::show))
        .route("/cards", get(cards::list))
        .route("/cards/{id}", get(cards::show).put(cards::edit))
        .route("/cards/{id}/simulation", get(cards::simulation))
        .route(
            "/cards/{id}/statements/{cutoff}",
            put(cards::statements::put).delete(cards::statements::delete),
        )
        .route("/cards/{id}/statements/{cutoff}/costs", post(cards::statements::record_costs))
        .route("/categories", get(http::categories::list).post(http::categories::create))
        .route("/categories/{id}", put(http::categories::edit))
        .route("/concepts", get(http::concepts::show).put(http::concepts::learn))
        .route("/cdts", post(investments::cdts::create))
        .route("/cdts/{id}", put(investments::cdts::edit).delete(investments::cdts::delete))
        .route(
            "/cdts/{id}/payments/{date}",
            put(investments::cdts::receive).delete(investments::cdts::forget_payment),
        )
        .route(
            "/cdts/{id}/closing",
            put(investments::cdts::close).delete(investments::cdts::reopen),
        )
        .route("/cdts/{id}/renewal", post(investments::cdts::renew))
        .route("/files/{id}", get(files::download))
        .route("/goals", get(http::goals::list).post(http::goals::create))
        .route("/goals/{id}", put(http::goals::edit).delete(http::goals::delete))
        .route("/goals/{id}/shares", put(http::goals::share_out))
        .route("/goals/{id}/closing", put(http::goals::close).delete(http::goals::reopen))
        .route("/investments", get(investments::list))
        .route("/loans", get(http::loans::list).post(http::loans::create))
        .route("/loans/{id}", put(http::loans::edit).delete(http::loans::delete))
        .route("/loans/{id}/payments", post(http::loans::pay))
        .route("/loans/{id}/payments/{transaction}", delete(http::loans::forget))
        .route("/loans/{id}/payments/{transaction}/interest", put(http::loans::set_interest))
        .route("/language", get(http::language::show).put(http::language::save))
        .route("/look", get(http::look::show).put(http::look::save))
        .route("/rates", get(http::rates::rates).put(http::rates::save_rate))
        .route("/region", get(http::region::show).put(http::region::save))
        .route("/region/options", get(http::region::options))
        .route("/schedules", get(schedules::list).post(schedules::create))
        .route(
            "/schedules/{id}",
            get(schedules::show).put(schedules::edit).delete(schedules::delete),
        )
        .route("/schedules/{id}/price", put(schedules::change_price))
        .route("/schedules/{id}/status", put(schedules::change_status))
        .route(
            "/schedules/{id}/occurrences/{date}",
            put(schedules::occurrences::resolve).delete(schedules::occurrences::reopen),
        )
        .route("/start-over", post(start_over::start_over))
        .route("/transactions", get(http::transactions::list).post(http::transactions::create))
        .route("/transactions/export", get(http::export::transactions))
        .route("/transactions/batch", post(http::transactions::batch))
        .route("/transactions/restore", post(http::transactions::restore))
        .route(
            "/transactions/{id}",
            get(http::transactions::show)
                .put(http::transactions::edit)
                .delete(http::transactions::delete),
        )
        .route("/transactions/{id}/files/{file}", delete(files::detach))
        .route("/suggestions", get(http::transactions::suggestions))
        .route("/summary", get(http::summary::show))
        .route("/trends", get(http::trends::show))
        .merge(imports)
        .merge(attachments)
}

pub async fn unknown() -> ApiError {
    ApiError::NotFound(ErrorCode::RouteNotFound)
}
