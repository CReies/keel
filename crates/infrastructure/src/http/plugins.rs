//! Everyone sees which plugins there are. Only the administrator installs, updates or removes them.

use crate::error::ApiResult;
use crate::http::JsonBody;
use crate::plugins::package;
use crate::session::Admin;
use crate::sqlite::{Sqlite, db::in_thread};
use crate::{AppState, Hub};
use axum::{
    Json,
    body::Bytes,
    extract::{Path, Query, State},
};
use keel_application::assistant::settings::KeyState;
use keel_application::error::AppError;
use keel_application::plugins::official::{OfferedPlugin, offers};
use keel_application::plugins::prices::PluginKeyInput;
use keel_application::plugins::{self, Package, Plugin, PluginPreview, PluginSource, Plugins};
use keel_domain::statements::Product;
use serde::Deserialize;

/// Only of who asks: the administrator does not see what the others import.
async fn used(e: &AppState) -> ApiResult<Vec<Product>> {
    e.db.read(|c| Ok(Sqlite(c).used_products()?)).await
}

async fn open(file: Bytes) -> ApiResult<Package> {
    in_thread(move || Ok(package::open(&file).map_err(AppError::from)?)).await
}

/// The sites that whoever installs it saw, separated by commas.
#[derive(Deserialize)]
pub struct Accepted {
    #[serde(default)]
    sites: String,
}

async fn install(
    h: &Hub,
    package: Package,
    source: PluginSource,
    accepted: Accepted,
) -> ApiResult<Json<Plugin>> {
    let (now, vault) = (h.clock.seconds(), h.secrets.clone());
    let id = package.manifest.id.clone();
    let sites: Vec<String> = accepted.sites.split(',').map(str::to_owned).collect();
    let done = move |c: &rusqlite::Transaction| {
        plugins::install(&Sqlite(c), &package, source, &sites, now)?;
        Ok(Json(plugins::find(&Sqlite(c), &id, &vault)?))
    };
    h.system.write(done).await
}

pub async fn list(e: AppState) -> ApiResult<Json<Plugins>> {
    Ok(Json(plugins::list(&e.shelf.installed().await?, &used(&e).await?, &e.shelf.secrets)?))
}

pub async fn official(_: Admin, e: AppState) -> ApiResult<Json<Vec<OfferedPlugin>>> {
    let list = e.shelf.official().await?;
    Ok(Json(offers(&list, &e.shelf.installed().await?, &used(&e).await?)))
}

pub async fn install_official(
    _: Admin,
    State(h): State<Hub>,
    Path(id): Path<String>,
    Query(accepted): Query<Accepted>,
) -> ApiResult<Json<Plugin>> {
    let package = h.shelf.bring(&id).await?;
    install(&h, package, PluginSource::Official, accepted).await
}

pub async fn preview_file(
    _: Admin,
    State(h): State<Hub>,
    file: Bytes,
) -> ApiResult<Json<PluginPreview>> {
    let package = open(file).await?;
    h.system.read(move |c| Ok(Json(plugins::preview(&Sqlite(c), &package)?))).await
}

pub async fn install_file(
    _: Admin,
    State(h): State<Hub>,
    Query(accepted): Query<Accepted>,
    file: Bytes,
) -> ApiResult<Json<Plugin>> {
    install(&h, open(file).await?, PluginSource::File, accepted).await
}

pub async fn save_key(
    _: Admin,
    State(h): State<Hub>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<PluginKeyInput>,
) -> ApiResult<Json<KeyState>> {
    let vault = h.secrets.clone();
    let done = move |c: &rusqlite::Transaction| {
        Ok(Json(plugins::prices::save_key(&Sqlite(c), &vault, &id, &d)?))
    };
    let state = h.system.write(done).await?;
    h.want_prices();
    Ok(state)
}

pub async fn remove(_: Admin, State(h): State<Hub>, Path(id): Path<String>) -> ApiResult<Json<()>> {
    h.system.write(move |c| Ok(Json(plugins::remove(&Sqlite(c), &id)?))).await
}
