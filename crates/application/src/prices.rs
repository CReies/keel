//! Public prices: the official dollar, the other currencies, the unit value of the funds and what the
//! plugins ask for. Only the public code of something, or those of two currencies, is sent. If a source fails, the last value
//! known stays with its date.

mod quotes;
mod sources;

use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use crate::region::RegionReads;
use jiff::civil::Date;
use keel_domain::{
    money::{Currency, decimal::Decimal},
    text::normalize,
};
pub use quotes::{AssetQuote, SentQuote};
use serde::{Deserialize, Serialize};
pub use sources::{Quotes, Source, Target, Wanted, wanted};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "investments/")]
pub enum PriceSource {
    Manual,
    Official,
    /// Taken from the last purchase or sale.
    Operation,
}

impl PriceSource {
    pub fn from_code(code: &str) -> Self {
        if code == "manual" { Self::Manual } else { Self::Official }
    }
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct ExchangeRate {
    pub currency: Currency,
    #[ts(type = "string")]
    pub date: Date,
    /// How much of the main currency each unit is.
    pub rate: Decimal,
    pub source: PriceSource,
    /// The source did not answer the last time.
    pub stale: bool,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct ExchangeRateInput {
    pub currency: Currency,
    #[ts(type = "string")]
    pub date: Date,
    pub rate: Decimal,
}

/// A participation of a fund, with the value of its unit.
#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct Fund {
    pub code: String,
    pub name: String,
    pub entity: String,
    pub participation: String,
    pub price: Decimal,
    #[ts(type = "string")]
    pub date: Date,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct AssetPrice {
    #[ts(type = "string")]
    pub date: Date,
    pub price: Decimal,
    pub source: PriceSource,
}

/// An asset whose price arrives by itself.
pub struct AssetCheck {
    pub id: String,
    pub source: Source,
    /// The last one that arrived.
    pub last: Option<Date>,
    /// When the source answered for the last time.
    pub answered: Option<i64>,
}

pub trait PriceReads {
    /// In the main currency.
    fn rate_on(&self, currency: Currency, date: Date) -> AppResult<Option<ExchangeRate>>;
    /// The currencies with some rate in the main one.
    fn rated(&self) -> AppResult<Vec<Currency>>;
    /// The currencies of the accounts, and the day of the last official rate of each.
    fn rate_checks(&self) -> AppResult<Vec<(Currency, Option<Date>)>>;
    fn asset_checks(&self) -> AppResult<Vec<AssetCheck>>;
}

pub trait PriceWrites {
    fn save_manual_rate(&self, d: &ExchangeRateInput) -> AppResult<()>;
    fn save_official_prices(
        &self,
        target: &Target,
        found: Option<&Quotes>,
        now: i64,
    ) -> AppResult<()>;
}

/// Receives only public codes and a date, never an account or a user.
pub trait PriceFeed {
    /// Whether it is asked at all: the owner may have turned it off.
    fn has(&self, source: &Source) -> bool;
    fn quotes(&self, source: Source, since: Date)
    -> impl Future<Output = AppResult<Quotes>> + Send;
}

pub fn all_rates(c: &(impl PriceReads + ?Sized), date: Date) -> AppResult<Vec<ExchangeRate>> {
    let found = c.rated()?.into_iter().map(|m| c.rate_on(m, date));
    Ok(found.collect::<AppResult<Vec<_>>>()?.into_iter().flatten().collect())
}

/// A typed rate is worth more than the official one of the same day.
pub fn save_rate(
    c: &(impl PriceReads + PriceWrites + RegionReads + ?Sized),
    d: ExchangeRateInput,
    today: Date,
) -> AppResult<Vec<ExchangeRate>> {
    check_date(d.date)?;
    if d.currency == c.region()?.currency || d.rate.is_zero() {
        return Err(AppError::Invalid(ErrorCode::InvalidPrice));
    }
    if d.date > today {
        return Err(AppError::Invalid(ErrorCode::FutureInvestment));
    }

    c.save_manual_rate(&d)?;
    all_rates(c, today)
}

pub fn search(list: &[Fund], text: &str) -> Vec<Fund> {
    let words: Vec<String> = normalize(text).split_whitespace().map(str::to_owned).collect();
    let matches = |f: &&Fund| {
        let text = normalize(&format!("{} {}", f.name, f.entity));
        words.iter().all(|w| text.contains(w.as_str()))
    };

    list.iter().filter(matches).take(60).cloned().collect()
}

/// The five numbers that identify a participation, joined by hyphens.
pub fn is_fund_code(code: &str) -> bool {
    let number = |p: &str| (1..=12).contains(&p.len()) && p.bytes().all(|b| b.is_ascii_digit());
    code.split('-').count() == 5 && code.split('-').all(number)
}
