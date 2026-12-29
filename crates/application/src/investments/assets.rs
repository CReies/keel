//! Funds and stocks: purchases, sales, dividends and prices.
use super::{Place, check_name, check_past};
use crate::input::check_id;
use crate::{
    Reading, Writing,
    error::{AppError, AppResult, ErrorCode},
    prices::{self, AssetPrice, AssetQuote, PriceSource, SentQuote},
};
use jiff::civil::Date;
use keel_domain::investments::holding::{
    HoldingError, LocalGain, Operation, OperationKind, position,
};
pub use keel_domain::investments::platforms::AssetKind;
use keel_domain::money::decimal::Decimal;
use keel_domain::money::{Currency, sum};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct AssetView {
    pub id: String,
    pub account_id: String,
    pub name: String,
    pub kind: AssetKind,
    pub currency: Currency,
    /// If its price arrives by itself.
    pub fund_code: Option<String>,
    pub quote: Option<AssetQuote>,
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
    /// The same gain in the main currency. Only for another one, if all its rates are known.
    pub local: Option<LocalGain>,
    #[serde(skip)]
    #[ts(skip)]
    pub(super) cash: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "investments/")]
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
#[ts(export, export_to = "investments/")]
pub struct AssetDetail {
    pub asset: AssetView,
    pub operations: Vec<OperationView>,
    /// The most recent ones first.
    pub prices: Vec<AssetPrice>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct NewAsset {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub place: Place,
    pub name: String,
    pub kind: AssetKind,
    pub fund_code: Option<String>,
    #[serde(default)]
    #[ts(optional = nullable)]
    pub quote: Option<AssetQuote>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct AssetEdit {
    pub version: i64,
    pub name: String,
    pub kind: AssetKind,
    pub fund_code: Option<String>,
    /// If it is not sent, it stays as it was: an older app does not know about it.
    #[serde(default)]
    #[ts(optional = nullable, as = "Option<AssetQuote>")]
    pub quote: SentQuote,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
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
    /// How much of the main currency each unit is. Empty takes the one in force that day.
    pub fx: Option<Decimal>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct AssetPriceInput {
    #[ts(type = "string")]
    pub date: Date,
    pub price: Decimal,
}

pub struct Stored {
    pub id: String,
    pub account_id: String,
    pub name: String,
    pub kind: AssetKind,
    pub currency: Currency,
    pub fund_code: Option<String>,
    pub quote: Option<AssetQuote>,
    pub version: i64,
    pub stale: bool,
}

pub trait AssetReads {
    fn assets(&self, account: Option<&str>, id: Option<&str>) -> AppResult<Vec<Stored>>;
    fn operations(&self, asset: &str) -> AppResult<Vec<OperationView>>;
    fn known_prices(&self, id: &str, today: Date, limit: u32) -> AppResult<Vec<AssetPrice>>;
    fn has_asset(&self, id: &str) -> AppResult<bool>;
    fn has_operations(&self, id: &str) -> AppResult<bool>;
    fn operation_version(&self, operation: &str) -> AppResult<Option<(String, i64)>>;
}

pub trait AssetWrites {
    fn insert_asset(
        &self,
        id: &str,
        account: &str,
        name: &str,
        d: &NewAsset,
        now: i64,
    ) -> AppResult<()>;
    fn clear_prices(&self, id: &str) -> AppResult<()>;
    fn edit_asset(
        &self,
        id: &str,
        name: &str,
        d: &AssetEdit,
        quote: Option<&AssetQuote>,
    ) -> AppResult<()>;
    fn remove_asset(&self, id: &str) -> AppResult<()>;
    fn save_operation(
        &self,
        id: &str,
        operation: &str,
        d: &OperationInput,
        fx: Option<Decimal>,
        now: i64,
    ) -> AppResult<()>;
    fn remove_operation(&self, id: &str, operation: &str, version: i64) -> AppResult<usize>;
    fn save_asset_price(&self, id: &str, d: &AssetPriceInput) -> AppResult<()>;
    fn remove_asset_price(&self, id: &str, date: Date) -> AppResult<()>;
}

pub fn views(c: &dyn Reading, account: Option<&str>, today: Date) -> AppResult<Vec<AssetView>> {
    load(c, account, None, today)
}

fn find(c: &dyn Reading, id: &str, today: Date) -> AppResult<AssetView> {
    load(c, None, Some(id), today)?.pop().ok_or(AppError::NotFound(ErrorCode::AssetNotFound))
}

fn load(
    c: &dyn Reading,
    account: Option<&str>,
    id: Option<&str>,
    today: Date,
) -> AppResult<Vec<AssetView>> {
    let rows = c.assets(account, id)?;
    rows.into_iter().map(|s| view(c, s, today)).collect()
}

pub(super) fn rules(list: &[OperationView]) -> Vec<Operation> {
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

impl From<HoldingError> for AppError {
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

/// The price of the last purchase or sale: enough while there is no newer one.
fn traded_price(list: &[Operation]) -> Option<AssetPrice> {
    let trades = list.iter().filter(|o| o.kind != OperationKind::Dividend && o.amount > 0);
    let last = trades.max_by_key(|o| o.date)?;
    let price = Decimal::unit_price(last.amount, last.units)?;
    Some(AssetPrice { date: last.date, price, source: PriceSource::Operation })
}

fn view(c: &dyn Reading, s: Stored, today: Date) -> AppResult<AssetView> {
    let mut operations = rules(&c.operations(&s.id)?);
    // On a past day, only what had happened.
    operations.retain(|o| o.date <= today);
    let foreign = s.currency != c.region()?.currency;
    if foreign {
        // The main currency may have changed since it was recorded.
        for o in operations.iter_mut().filter(|o| o.fx.is_none()) {
            o.fx = c.rate_on(s.currency, o.date)?.map(|r| r.rate);
        }
    }
    let p = position(&operations)?;
    let known = c.known_prices(&s.id, today, 1)?.pop();
    let traded = traded_price(&operations);
    let price = match (known, traded) {
        (Some(k), Some(t)) => Some(if k.date >= t.date { k } else { t }),
        (k, t) => k.or(t),
    };
    let value = p.value(price.as_ref().map(|x| x.price))?;
    let local = match c.rate_on(s.currency, today)? {
        Some(fx) if foreign => p.local_gain(value, fx.rate)?,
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
        quote: s.quote,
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

fn detail(c: &dyn Reading, id: &str, today: Date) -> AppResult<AssetDetail> {
    Ok(AssetDetail {
        asset: find(c, id, today)?,
        operations: c.operations(id)?,
        prices: c.known_prices(id, today, 30)?,
    })
}

mod changes;
pub use changes::*;
