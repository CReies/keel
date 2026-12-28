use crate::error::{ApiError, ErrorCode};
use crate::http::{cards, investments};
use crate::plugins::package::MAX_SIZE as MAX_PLUGIN;
use crate::{
    Hub, assistant, backups, discord, files, http, import, schedules, session, start_over, users,
};
use axum::{
    Json, Router,
    extract::{DefaultBodyLimit, FromRequest, rejection::JsonRejection},
    http::{HeaderName, HeaderValue, header},
    middleware::{from_fn, from_fn_with_state},
    routing::{delete, get, post, put},
};
use tower_http::{
    compression::CompressionLayer,
    services::{ServeDir, ServeFile},
    set_header::SetResponseHeaderLayer,
};

/// JSON whose parsing error answers in the same format as the others.
#[derive(FromRequest)]
#[from_request(via(Json), rejection(ApiError))]
pub struct JsonBody<T>(pub T);

impl From<JsonRejection> for ApiError {
    fn from(r: JsonRejection) -> Self {
        tracing::debug!(detail = %r.body_text(), "request rejected");
        ApiError::Invalid(ErrorCode::InvalidData)
    }
}

/// The voice notes of the Banker use the microphone; nothing else of the device is asked for.
const PERMISSIONS: &str = "camera=(), geolocation=(), microphone=(self), payment=(), usb=()";

const CSP: &str = "default-src 'self'; img-src 'self' data:; style-src 'self'; \
                   object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

pub fn create_app(state: Hub) -> Router {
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
    let messages = Router::new()
        .route("/conversations/{id}/messages", post(assistant::send))
        .layer(DefaultBodyLimit::max(assistant::MAX_SIZE));
    let plugins = Router::new()
        .route("/plugins", get(http::plugins::list))
        .route("/plugins/official", get(http::plugins::official))
        .route("/plugins/official/{id}", post(http::plugins::install_official))
        .route("/plugins/file", post(http::plugins::install_file))
        .route("/plugins/file/preview", post(http::plugins::preview_file))
        .route("/plugins/installed/{id}", delete(http::plugins::remove))
        .route("/plugins/installed/{id}/key", put(http::plugins::save_key))
        .route("/companions", get(http::companions::list).post(http::companions::add))
        .route("/companions/preview", post(http::companions::preview))
        .route("/companions/{id}", delete(http::companions::remove))
        .layer(DefaultBodyLimit::max(MAX_PLUGIN));
    let attachments = Router::new()
        .route("/transactions/{id}/files", post(files::attach))
        .layer(DefaultBodyLimit::max(files::MAX_SIZE));
    let private_routes = Router::new()
        .route("/assistant", get(assistant::show).put(assistant::save))
        .route("/assistant/unlock", post(assistant::unlock))
        .route("/assistant/services", get(assistant::list_services).put(assistant::save_services))
        .route("/devices", get(session::devices))
        .route("/devices/{id}", delete(session::revoke))
        .route("/sessions", get(session::sessions))
        .route("/sessions/{id}", delete(session::close))
        .route("/me", put(users::rename))
        .route("/me/password", put(session::change_password))
        .route("/users", get(users::list).post(users::invite))
        .route("/users/{id}", put(users::set_status))
        .route("/users/{id}/code", post(users::renew_code))
        .route("/discord", get(discord::show).put(discord::save).delete(discord::remove))
        .route("/discord/code", post(discord::new_code))
        .route("/discord/link", delete(discord::unlink))
        .route("/conversations", get(assistant::list))
        .route("/conversations/{id}", get(assistant::show_conversation).delete(assistant::delete))
        .route("/proposals/{id}/confirm", post(assistant::confirm))
        .route("/proposals/{id}/cancel", post(assistant::cancel))
        .route("/proposals/{id}/undo", post(assistant::undo))
        .route("/accounts", get(http::accounts::list).post(http::accounts::create))
        .route("/accounts/{id}", put(http::accounts::edit))
        .route("/accounts/{id}/reconciliation", get(http::reconciliation::show))
        .route("/accounts/{id}/closings", post(http::reconciliation::close))
        .route("/accounts/{id}/closings/{date}", delete(http::reconciliation::reopen))
        .route("/backups", get(backups::list).post(backups::back_up_now))
        .route("/backups/{name}", get(backups::download))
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
        .route("/files/{id}", get(files::download))
        .route("/funds", get(http::prices::search_funds))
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
        .route("/look", get(http::look::show).put(http::look::save))
        .route("/prices/quote", get(http::prices::quote))
        .route("/prices/refresh", post(http::prices::refresh))
        .route("/rates", get(http::prices::rates).put(http::prices::save_rate))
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
        .route("/transactions", get(http::transactions::list).post(http::transactions::create))
        .route("/transactions/export", get(http::export::transactions))
        .route("/transactions/batch", post(http::transactions::batch))
        .route("/start-over", post(start_over::start_over))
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
        .merge(messages)
        .merge(attachments)
        .merge(plugins)
        .route_layer(from_fn_with_state(state.clone(), session::require));
    let api = Router::new()
        .route("/health", get(|| async { "ok" }))
        .route("/session", get(session::show).post(session::login))
        .route("/session", delete(session::logout))
        .route("/setup", post(session::setup))
        .merge(private_routes)
        .fallback(|| async { ApiError::NotFound(ErrorCode::RouteNotFound) })
        .layer(from_fn(session::same_origin))
        .layer(header(header::CACHE_CONTROL, "no-store"));

    let web = &state.config.web;
    let assets = Router::new()
        .fallback_service(ServeDir::new(web.join("assets")))
        .layer(header(header::CACHE_CONTROL, "public, max-age=31536000, immutable"));
    let pages = ServeDir::new(web).fallback(ServeFile::new(web.join("index.html")));

    // Without KEEL_HTTPS the browser must still be able to come back over plain HTTP.
    let hsts = state.config.https.then(|| HeaderValue::from_static("max-age=31536000"));
    Router::new()
        .nest("/api", api)
        .nest("/assets", assets)
        .fallback_service(pages)
        .layer(header(header::CONTENT_SECURITY_POLICY, CSP))
        // The browser asks every time whether the page and its worker changed.
        .layer(header(header::CACHE_CONTROL, "no-cache"))
        .layer(header(header::X_CONTENT_TYPE_OPTIONS, "nosniff"))
        .layer(header(header::REFERRER_POLICY, "no-referrer"))
        .layer(header(HeaderName::from_static("permissions-policy"), PERMISSIONS))
        .layer(SetResponseHeaderLayer::if_not_present(header::STRICT_TRANSPORT_SECURITY, hsts))
        .layer(CompressionLayer::new())
        .with_state(state)
}

fn header(name: HeaderName, value: &'static str) -> SetResponseHeaderLayer<HeaderValue> {
    SetResponseHeaderLayer::if_not_present(name, HeaderValue::from_static(value))
}
