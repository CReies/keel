use crate::http::investments;
use crate::plugins::package::MAX_SIZE as MAX_PLUGIN;
use crate::{Hub, assistant, backups, chats, http, import, session, start_over, users};
use axum::{
    Router,
    extract::DefaultBodyLimit,
    http::{HeaderName, HeaderValue, header},
    middleware::{from_fn, from_fn_with_state},
    routing::{delete, get, post, put},
};
use tower_http::{
    compression::CompressionLayer,
    services::{ServeDir, ServeFile},
    set_header::SetResponseHeaderLayer,
};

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
        .route("/conversations", get(assistant::list))
        .route("/conversations/{id}", get(assistant::show_conversation).delete(assistant::delete))
        .route("/proposals/{id}/confirm", post(assistant::confirm))
        .route("/proposals/{id}/cancel", post(assistant::cancel))
        .route("/proposals/{id}/undo", post(assistant::undo))
        .route("/backups", get(backups::list).post(backups::back_up_now))
        .route("/backups/{name}", get(backups::download))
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
        .route("/funds", get(http::prices::search_funds))
        .route("/prices/quote", get(http::prices::quote))
        .route("/prices/refresh", post(http::prices::refresh))
        .route("/rates", get(http::prices::rates).put(http::prices::save_rate))
        .route("/start-over", post(start_over::start_over))
        .merge(http::routes::finances())
        .merge(imports)
        .merge(messages)
        .merge(chats::routes(chats::Service::Discord))
        .merge(chats::routes(chats::Service::Telegram))
        .merge(plugins)
        .route_layer(from_fn_with_state(state.clone(), session::require));
    let api = Router::new()
        .route("/health", get(|| async { "ok" }))
        .route("/session", get(session::show).post(session::login))
        .route("/session", delete(session::logout))
        .route("/setup", post(session::setup))
        .merge(private_routes)
        .fallback(http::routes::unknown)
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
