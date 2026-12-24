//! Funds and stocks: purchases, sales, dividends and prices.

use super::cdts::Version;
use super::{Place, check_name, check_past};
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode, is_duplicate};
use crate::prices::{self, PriceSource, stored_date, stored_decimal};
use crate::transactions::check_id;
use crate::web::JsonBody;
use axum::{
    Json,
    extract::{Path, Query, State},
};
use jiff::civil::Date;
use keel_core::decimal::Decimal;
use keel_core::holding::{HoldingError, LocalGain, Operation, OperationKind, position};
use keel_core::money::{Currency, sum};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum AssetKind {
    Fund,
    Stock,
}

impl AssetKind {
    fn code(self) -> &'static str {
        match self {
            Self::Fund => "fund",
            Self::Stock => "stock",
        }
    }
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct AssetPrice {
    #[ts(type = "string")]
    pub date: Date,
    pub price: Decimal,
    pub source: PriceSource,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct AssetView {
    pub id: String,
    pub account_id: String,
    pub name: String,
    pub kind: AssetKind,
    pub currency: Currency,
    /// If its price arrives by itself.
    pub fund_code: Option<String>,
    pub version: i64,
    pub units: Decimal,
    /// The last one known. Without one it is worth what it cost.
    pub price: Option<AssetPrice>,
    /// The source did not answer the last time.
    pub stale: bool,
    pub value: i64,
    /// Of what is still held, with its commissions.
    pub cost: i64,
    pub unrealized: i64,
    /// From what was sold.
    pub realized: i64,
    pub dividends: i64,
    pub gain: i64,
    /// The same gain in pesos. Only for another currency, if all its rates are known.
    pub local: Option<LocalGain>,
    #[serde(skip)]
    #[ts(skip)]
    pub(super) cash: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct OperationView {
    pub id: String,
    pub version: i64,
    #[ts(type = "string")]
    pub date: Date,
    pub kind: OperationKind,
    pub units: Decimal,
    pub amount: i64,
    pub fee: i64,
    pub fx: Option<Decimal>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct AssetDetail {
    pub asset: AssetView,
    pub operations: Vec<OperationView>,
    /// The most recent ones first.
    pub prices: Vec<AssetPrice>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct NewAsset {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub place: Place,
    pub name: String,
    pub kind: AssetKind,
    pub fund_code: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct AssetEdit {
    pub version: i64,
    pub name: String,
    pub kind: AssetKind,
    pub fund_code: Option<String>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct OperationInput {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    /// Zero for a new one.
    pub version: i64,
    #[ts(type = "string")]
    pub date: Date,
    pub kind: OperationKind,
    /// Zero for a dividend.
    pub units: Decimal,
    /// Before the commission.
    pub amount: i64,
    pub fee: i64,
    /// Pesos for each unit of the currency. Empty takes the one in force that day.
    pub fx: Option<Decimal>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct AssetPriceInput {
    #[ts(type = "string")]
    pub date: Date,
    pub price: Decimal,
}

pub fn views(c: &Connection, account: Option<&str>, today: Date) -> ApiResult<Vec<AssetView>> {
    load(c, account, None, today)
}

fn find(c: &Connection, id: &str, today: Date) -> ApiResult<AssetView> {
    load(c, None, Some(id), today)?.pop().ok_or(ApiError::NotFound(ErrorCode::AssetNotFound))
}

struct Stored {
    id: String,
    account_id: String,
    name: String,
    kind: AssetKind,
    currency: Currency,
    fund_code: Option<String>,
    version: i64,
    stale: bool,
}

fn load(
    c: &Connection,
    account: Option<&str>,
    id: Option<&str>,
    today: Date,
) -> ApiResult<Vec<AssetView>> {
    let rows: Vec<Stored> = c
        .prepare_cached(
            "SELECT a.id, a.account_id, a.name, a.kind, k.currency, a.fund_code, a.version,
                    a.fund_code IS NOT NULL
                      AND coalesce((SELECT failed FROM price_checks WHERE source = a.id), 0)
             FROM assets a JOIN accounts k ON k.id = a.account_id
             WHERE (?1 IS NULL OR a.account_id = ?1) AND (?2 IS NULL OR a.id = ?2)
             ORDER BY a.name, a.id",
        )?
        .query_map(params![account, id], |f| {
            Ok(Stored {
                id: f.get(0)?,
                account_id: f.get(1)?,
                name: f.get(2)?,
                kind: if f.get_ref(3)?.as_str()? == "fund" {
                    AssetKind::Fund
                } else {
                    AssetKind::Stock
                },
                currency: Currency::from_code(f.get_ref(4)?.as_str()?)
                    .ok_or(rusqlite::Error::InvalidQuery)?,
                fund_code: f.get(5)?,
                version: f.get(6)?,
                stale: f.get(7)?,
            })
        })?
        .collect::<Result<_, _>>()?;
    rows.into_iter().map(|s| view(c, s, today)).collect()
}

fn operations(c: &Connection, asset: &str) -> ApiResult<Vec<OperationView>> {
    type Row = (String, i64, String, String, String, i64, i64, Option<String>);
    let rows: Vec<Row> = c
        .prepare_cached(
            "SELECT id, version, date, kind, units, amount, fee, fx FROM operations
             WHERE asset_id = ?1 ORDER BY date DESC, id DESC",
        )?
        .query_map([asset], |f| {
            Ok((
                f.get(0)?,
                f.get(1)?,
                f.get(2)?,
                f.get(3)?,
                f.get(4)?,
                f.get(5)?,
                f.get(6)?,
                f.get(7)?,
            ))
        })?
        .collect::<Result<_, _>>()?;
    rows.into_iter()
        .map(|(id, version, date, kind, units, amount, fee, fx)| {
            Ok(OperationView {
                id,
                version,
                date: stored_date(&date)?,
                kind: OperationKind::from_code(&kind)
                    .ok_or_else(|| ApiError::Internal(format!("operation kind: {kind}")))?,
                units: stored_decimal(&units)?,
                amount,
                fee,
                fx: fx.as_deref().map(stored_decimal).transpose()?,
            })
        })
        .collect()
}

fn rules(list: &[OperationView]) -> Vec<Operation> {
    list.iter()
        .map(|o| Operation {
            date: o.date,
            kind: o.kind,
            units: o.units,
            amount: o.amount,
            fee: o.fee,
            fx: o.fx,
        })
        .collect()
}

impl From<HoldingError> for ApiError {
    fn from(e: HoldingError) -> Self {
        Self::Invalid(match e {
            HoldingError::Incomplete => ErrorCode::InvalidOperation,
            HoldingError::NotEnoughUnits(date) => {
                ErrorCode::NotEnoughUnits { date: date.to_string() }
            }
            HoldingError::OutOfRange => ErrorCode::AmountTooLarge,
        })
    }
}

fn known_prices(c: &Connection, id: &str, today: Date, limit: u32) -> ApiResult<Vec<AssetPrice>> {
    let rows: Vec<(String, String, String)> = c
        .prepare_cached(
            "SELECT date, price, source FROM asset_prices WHERE asset_id = ?1 AND date <= ?2
             ORDER BY date DESC LIMIT ?3",
        )?
        .query_map(params![id, today.to_string(), limit], |f| {
            Ok((f.get(0)?, f.get(1)?, f.get(2)?))
        })?
        .collect::<Result<_, _>>()?;
    rows.into_iter()
        .map(|(date, price, source)| {
            Ok(AssetPrice {
                date: stored_date(&date)?,
                price: stored_decimal(&price)?,
                source: PriceSource::from_code(&source),
            })
        })
        .collect()
}

/// The price of the last purchase or sale: enough while there is no newer one.
fn traded_price(list: &[Operation]) -> Option<AssetPrice> {
    let trades = list.iter().filter(|o| o.kind != OperationKind::Dividend && o.amount > 0);
    let last = trades.max_by_key(|o| o.date)?;
    let price = Decimal::unit_price(last.amount, last.units)?;
    Some(AssetPrice { date: last.date, price, source: PriceSource::Operation })
}

fn view(c: &Connection, s: Stored, today: Date) -> ApiResult<AssetView> {
    let mut operations = rules(&operations(c, &s.id)?);
    // On a past day, only what had happened.
    operations.retain(|o| o.date <= today);
    let p = position(&operations)?;
    let known = known_prices(c, &s.id, today, 1)?.pop();
    let traded = traded_price(&operations);
    let price = match (known, traded) {
        (Some(k), Some(t)) => Some(if k.date >= t.date { k } else { t }),
        (k, t) => k.or(t),
    };
    let value = p.value(price.as_ref().map(|x| x.price))?;
    let local = match prices::rate_on(c, s.currency, today)? {
        Some(fx) if s.currency != Currency::Cop => p.local_gain(value, fx.rate)?,
        _ => None,
    };
    let unrealized = value - p.cost;
    Ok(AssetView {
        id: s.id,
        account_id: s.account_id,
        name: s.name,
        kind: s.kind,
        currency: s.currency,
        fund_code: s.fund_code,
        version: s.version,
        units: p.units,
        price,
        stale: s.stale,
        value,
        cost: p.cost,
        unrealized,
        realized: p.realized,
        dividends: p.dividends,
        gain: sum([unrealized, p.realized, p.dividends])?,
        local,
        cash: sum(operations.iter().map(Operation::cash))?,
    })
}

fn detail(c: &Connection, id: &str, today: Date) -> ApiResult<Json<AssetDetail>> {
    Ok(Json(AssetDetail {
        asset: find(c, id, today)?,
        operations: operations(c, id)?,
        prices: known_prices(c, id, today, 30)?,
    }))
}

pub async fn show(
    State(e): State<AppState>,
    Path(id): Path<String>,
) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    e.db.read(move |c| detail(c, &id, today)).await
}

fn save_unique(r: rusqlite::Result<usize>) -> ApiResult<usize> {
    r.map_err(|e| {
        if is_duplicate(&e) { ApiError::Conflict(ErrorCode::AssetNameTaken) } else { e.into() }
    })
}

fn check_fund(code: Option<&str>, kind: AssetKind) -> ApiResult<()> {
    match code {
        Some(code) if kind != AssetKind::Fund || !prices::is_fund_code(code) => {
            Err(ApiError::Invalid(ErrorCode::InvalidData))
        }
        _ => Ok(()),
    }
}

pub async fn create(
    State(e): State<AppState>,
    JsonBody(d): JsonBody<NewAsset>,
) -> ApiResult<Json<AssetDetail>> {
    let (id, name) = (check_id(&d.id)?, check_name(&d.name)?);
    check_fund(d.fund_code.as_deref(), d.kind)?;
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let wanted = e.price_wanted.clone();
    e.db.write(move |c| {
        if !c.prepare_cached("SELECT 1 FROM assets WHERE id = ?1")?.exists([&id])? {
            let account = d.place.open(c, today, today, now)?;
            save_unique(c.execute(
                "INSERT INTO assets (id, account_id, name, kind, fund_code, created_at)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
                params![id, account.id, name, d.kind.code(), d.fund_code, now],
            ))?;
        }
        detail(c, &id, today)
    })
    .await
    .inspect(|_| wanted.notify_one())
}

fn current(c: &Connection, id: &str, version: i64, today: Date) -> ApiResult<AssetView> {
    let asset = find(c, id, today)?;
    if asset.version != version {
        return Err(ApiError::Conflict(ErrorCode::InvestmentChanged));
    }
    Ok(asset)
}

pub async fn edit(
    State(e): State<AppState>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<AssetEdit>,
) -> ApiResult<Json<AssetDetail>> {
    let name = check_name(&d.name)?;
    check_fund(d.fund_code.as_deref(), d.kind)?;
    let today = e.clock.today();
    let wanted = e.price_wanted.clone();
    e.db.write(move |c| {
        let asset = current(c, &id, d.version, today)?;
        if asset.fund_code != d.fund_code {
            // They belong to another fund. What was typed by hand stays.
            c.execute(
                "DELETE FROM asset_prices WHERE asset_id = ?1 AND source = 'official'",
                [&id],
            )?;
            c.execute("DELETE FROM price_checks WHERE source = ?1", [&id])?;
        }
        save_unique(c.execute(
            "UPDATE assets SET name = ?2, kind = ?3, fund_code = ?4, version = version + 1
             WHERE id = ?1",
            params![id, name, d.kind.code(), d.fund_code],
        ))?;
        detail(c, &id, today)
    })
    .await
    .inspect(|_| wanted.notify_one())
}

/// Only one without operations: the others are part of what was gained.
pub async fn delete(
    State(e): State<AppState>,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    let today = e.clock.today();
    e.db.write(move |c| {
        current(c, &id, v.version, today)?;
        if c.prepare_cached("SELECT 1 FROM operations WHERE asset_id = ?1")?.exists([&id])? {
            return Err(ApiError::Conflict(ErrorCode::AssetHasOperations));
        }
        c.execute("DELETE FROM assets WHERE id = ?1", [&id])?;
        c.execute("DELETE FROM price_checks WHERE source = ?1", [&id])?;
        Ok(Json(()))
    })
    .await
}

/// Saves a new operation or changes one that exists.
pub async fn operate(
    State(e): State<AppState>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<OperationInput>,
) -> ApiResult<Json<AssetDetail>> {
    let operation = check_id(&d.id)?;
    let (today, now) = (e.clock.today(), e.clock.seconds());
    check_past(d.date, today)?;
    e.db.write(move |c| {
        let asset = find(c, &id, today)?;
        super::holder(c, &asset.account_id, today)?;
        let saved: Option<(String, i64)> = c
            .query_row(
                "SELECT asset_id, version FROM operations WHERE id = ?1",
                [&operation],
                |f| Ok((f.get(0)?, f.get(1)?)),
            )
            .optional()?;
        match &saved {
            // The same request again: it was already saved.
            Some((owner, _)) if d.version == 0 && *owner == id => return detail(c, &id, today),
            Some((owner, version)) if *owner == id && *version == d.version => {}
            None if d.version == 0 => {}
            _ => return Err(ApiError::Conflict(ErrorCode::InvestmentChanged)),
        }
        let fx = match (asset.currency, d.fx) {
            (Currency::Cop, _) => None,
            (_, Some(fx)) if !fx.is_zero() => Some(fx),
            (currency, _) => prices::rate_on(c, currency, d.date)?.map(|r| r.rate),
        };
        c.execute(
            "INSERT INTO operations (id, asset_id, date, kind, units, amount, fee, fx, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)
             ON CONFLICT DO UPDATE SET date = excluded.date, kind = excluded.kind,
               units = excluded.units, amount = excluded.amount, fee = excluded.fee,
               fx = excluded.fx, version = version + 1",
            params![
                operation,
                id,
                d.date.to_string(),
                d.kind.code(),
                d.units.to_string(),
                d.amount,
                d.fee,
                fx.map(|x| x.to_string()),
                now
            ],
        )?;
        // Goes through the whole history again: a sale may be left without units.
        detail(c, &id, today)
    })
    .await
}

pub async fn delete_operation(
    State(e): State<AppState>,
    Path((id, operation)): Path<(String, String)>,
    Query(v): Query<Version>,
) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    e.db.write(move |c| {
        let deleted = c.execute(
            "DELETE FROM operations WHERE id = ?1 AND asset_id = ?2 AND version = ?3",
            params![operation, id, v.version],
        )?;
        if deleted == 0 {
            return Err(ApiError::Conflict(ErrorCode::InvestmentChanged));
        }
        detail(c, &id, today)
    })
    .await
}

pub async fn save_price(
    State(e): State<AppState>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<AssetPriceInput>,
) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    check_past(d.date, today)?;
    if d.price.is_zero() {
        return Err(ApiError::Invalid(ErrorCode::InvalidPrice));
    }
    e.db.write(move |c| {
        find(c, &id, today)?;
        c.execute(
            "INSERT INTO asset_prices VALUES (?1, ?2, ?3, 'manual')
             ON CONFLICT DO UPDATE SET price = excluded.price, source = 'manual'",
            params![id, d.date.to_string(), d.price.to_string()],
        )?;
        detail(c, &id, today)
    })
    .await
}

/// Forgets a typed price. If it belongs to a source, it brings its own again.
pub async fn delete_price(
    State(e): State<AppState>,
    Path((id, date)): Path<(String, Date)>,
) -> ApiResult<Json<AssetDetail>> {
    let today = e.clock.today();
    let wanted = e.price_wanted.clone();
    e.db.write(move |c| {
        c.execute(
            "DELETE FROM asset_prices WHERE asset_id = ?1 AND date = ?2 AND source = 'manual'",
            [&id, &date.to_string()],
        )?;
        detail(c, &id, today)
    })
    .await
    .inspect(|_| wanted.notify_one())
}
