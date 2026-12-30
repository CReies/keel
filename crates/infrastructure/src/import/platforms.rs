//! The statements of the platforms where investments are kept.

use super::{Record, entity};
use crate::error::ApiResult;
use crate::http::JsonBody;
use crate::sqlite::Sqlite;
use crate::{AppState, backups};
use axum::Json;
use jiff::civil::Date;
use keel_application::accounts;
use keel_application::error::AppResult;
use keel_application::import::{Effect, undo::LogEntry};
use keel_application::investments::assets;
use keel_application::investments::importing::{
    self, Item, PlatformLog, PlatformReading, PlatformResult, account_named, asset_named, gaps,
};
use keel_application::transactions::{self, Transaction};
use keel_domain::investments::platforms::{AssetKind, Platform, Platforms};
use keel_domain::investments::statement::InvestmentStatement;
use keel_domain::money::Currency;
use keel_domain::statements::Product;
use rusqlite::Connection;
use serde::Serialize;
use std::collections::BTreeMap;
use ts_rs::TS;
use uuid::Uuid;

#[derive(Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct PlatformStatements {
    pub platform: Product,
    pub name: String,
    pub currency: Currency,
    /// The Keel account it belongs to, if recognized.
    pub account_id: Option<String>,
    /// One per period, from oldest to newest.
    pub statements: Vec<InvestmentStatement>,
    pub duplicates: usize,
    /// A statement is missing between these dates.
    #[ts(type = "Array<[string, string]>")]
    pub gaps: Vec<(Date, Date)>,
    pub assets: Vec<PlatformAsset>,
}

/// One that the statements name.
#[derive(Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct PlatformAsset {
    pub code: String,
    pub name: String,
    pub kind: AssetKind,
    /// The one of Keel, if recognized.
    pub asset_id: Option<String>,
}

/// What is offered before anyone chooses. Saves nothing.
pub fn suggest(
    c: &Connection,
    platform: &Platform,
    list: Vec<InvestmentStatement>,
    today: Date,
) -> ApiResult<PlatformStatements> {
    let (s, code) = (Sqlite(c), platform.code.code());
    let total = list.len();
    let statements = importing::sort(list);
    let accounts = accounts::all(&s, today)?;
    let used = entity(c, "reading", Item::Platform.code(), code)?;
    let used = used.filter(|id| accounts.iter().any(|a| a.id == *id && !a.archived));
    let account_id = used.or_else(|| account_named(&accounts, platform).map(|a| a.id.clone()));
    let held = account_id.as_deref().map(|id| assets::views(&s, Some(id), today)).transpose()?;
    let held = held.unwrap_or_default();
    // The last name is the one it has now.
    let named: BTreeMap<_, _> =
        statements.iter().flat_map(|s| &s.assets).map(|a| (a.code.clone(), a.clone())).collect();
    let assets = named.into_values().map(|a| {
        let linked = entity(c, "reading", Item::AssetCode.code(), &format!("{code}|{}", a.code))?;
        let linked = linked.filter(|id| held.iter().any(|h| h.id == *id));
        let asset_id = linked.or_else(|| asset_named(&held, &a).map(|h| h.id.clone()));
        Ok(PlatformAsset { code: a.code, name: a.name, kind: a.kind, asset_id })
    });
    Ok(PlatformStatements {
        platform: platform.code.clone(),
        name: platform.name.clone(),
        currency: platform.currency,
        assets: assets.collect::<ApiResult<_>>()?,
        account_id,
        duplicates: total - statements.len(),
        gaps: gaps(&statements),
        statements,
    })
}

pub async fn preview(
    e: AppState,
    JsonBody(d): JsonBody<PlatformReading>,
) -> ApiResult<Json<PlatformResult>> {
    let (days, platforms) = ((e.clock.today(), e.clock.seconds()), e.shelf.platforms().await?);
    e.db.preview(move |c| Ok(Json(import(c, &platforms, d, days)?))).await
}

pub async fn confirm(
    e: AppState,
    JsonBody(d): JsonBody<PlatformReading>,
) -> ApiResult<Json<PlatformResult>> {
    backups::before(&e, "import").await?;
    let (days, platforms) = ((e.clock.today(), e.clock.seconds()), e.shelf.platforms().await?);
    e.db.write(move |c| Ok(Json(import(c, &platforms, d, days)?))).await
}

fn import(
    c: &Connection,
    platforms: &Platforms,
    d: PlatformReading,
    days: (Date, i64),
) -> ApiResult<PlatformResult> {
    let log = Record::open(c, "reading", &d.file, days.1)?;
    Ok(importing::import(&Sqlite(c), &log, platforms, d, days)?)
}

impl PlatformLog for Record<'_> {
    fn new_id(&self) -> String {
        Uuid::now_v7().to_string()
    }

    fn found(&self, item: Item, key: &str) -> AppResult<Option<String>> {
        Ok(self.find("reading", item.code(), key)?)
    }

    fn note(&self, item: Item, key: &str, id: &str, effect: Effect) -> AppResult<()> {
        Ok(self.record("reading", item.code(), key, id, effect, None)?)
    }

    fn link(&self, item: Item, key: &str, id: &str) -> AppResult<()> {
        Sqlite(self.c).forget_imported(item, key)?;
        self.note(item, key, id, Effect::Linked)
    }

    fn is_claimed(&self, operation: &str) -> AppResult<bool> {
        Sqlite(self.c).is_operation_imported(operation)
    }

    fn transaction(&self, id: &str) -> AppResult<Transaction> {
        transactions::find(&Sqlite(self.c), id)
    }
}

/// Takes back the operations of an import and the assets that nothing else uses. Says how many.
pub(super) fn revert(c: &Connection, entries: &[LogEntry]) -> ApiResult<usize> {
    let created = |item: Item| -> Vec<&String> {
        let of = entries.iter().filter(|e| e.kind == item.code() && e.was_created());
        of.map(|e| &e.entity).collect()
    };
    Ok(Sqlite(c).take_back_operations(&created(Item::Operation), &created(Item::Asset))?)
}
