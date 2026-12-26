//! Public prices: the official dollar and the unit value of the funds. Only the public code of a
//! fund is sent. If a source fails, the last value known stays with its date.

use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use jiff::{ToSpan, civil::Date};
use keel_domain::{
    money::{Currency, decimal::Decimal},
    text::normalize,
};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// Name the official dollar is noted with in `price_checks`.
pub const TRM_SOURCE: &str = "trm";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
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
#[ts(export)]
pub struct ExchangeRate {
    pub currency: Currency,
    #[ts(type = "string")]
    pub date: Date,
    /// Pesos for each unit.
    pub rate: Decimal,
    pub source: PriceSource,
    /// The source did not answer the last time.
    pub stale: bool,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct ExchangeRateInput {
    pub currency: Currency,
    #[ts(type = "string")]
    pub date: Date,
    pub rate: Decimal,
}

/// A participation of a fund, with the value of its unit.
#[derive(Debug, Clone, Serialize, TS)]
#[ts(export)]
pub struct Fund {
    pub code: String,
    pub name: String,
    pub entity: String,
    pub participation: String,
    pub price: Decimal,
    #[ts(type = "string")]
    pub date: Date,
}

pub type Quotes = Vec<(Date, Decimal)>;

/// One public source: the dollar, or a fund by its code.
pub type Source = Option<String>;

pub struct FundCheck {
    pub id: String,
    pub code: String,
    pub last: Option<Date>,
}

pub trait PriceReads {
    fn rate_on(&self, currency: Currency, date: Date) -> AppResult<Option<ExchangeRate>>;
    fn needs_rates(&self) -> AppResult<bool>;
    fn fund_checks(&self) -> AppResult<Vec<FundCheck>>;
}

pub trait PriceWrites {
    fn save_manual_rate(&self, d: &ExchangeRateInput) -> AppResult<()>;
    fn save_official_prices(&self, source: &str, found: Option<&Quotes>, now: i64)
    -> AppResult<()>;
}

/// Receives only a public code and a date, never an account or a user.
pub trait PriceFeed {
    fn quotes(&self, code: Source, since: Date) -> impl Future<Output = AppResult<Quotes>> + Send;
}

pub fn all_rates(c: &(impl PriceReads + ?Sized), date: Date) -> AppResult<Vec<ExchangeRate>> {
    let found = [Currency::Usd, Currency::Eur].map(|m| c.rate_on(m, date));
    Ok(found.into_iter().collect::<AppResult<Vec<_>>>()?.into_iter().flatten().collect())
}

/// A typed rate is worth more than the official one of the same day.
pub fn save_rate(
    c: &(impl PriceReads + PriceWrites + ?Sized),
    d: ExchangeRateInput,
    today: Date,
) -> AppResult<Vec<ExchangeRate>> {
    check_date(d.date)?;
    if d.currency == Currency::Cop || d.rate.is_zero() {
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

/// What a database lacks: the name it has there, its source and since when.
pub fn wanted(
    c: &(impl PriceReads + ?Sized),
    start: Date,
) -> AppResult<Vec<(String, Source, Date)>> {
    let mut wanted = vec![];
    if c.needs_rates()? {
        wanted.push((TRM_SOURCE.to_owned(), None, start));
    }
    for FundCheck { id, code, last } in c.fund_checks()? {
        let since = last.map_or(start, |date| date.saturating_sub(7.days()));
        wanted.push((id, Some(code), since));
    }
    Ok(wanted)
}

/// The five numbers that identify a participation, joined by hyphens.
pub fn is_fund_code(code: &str) -> bool {
    let number = |p: &str| (1..=12).contains(&p.len()) && p.bytes().all(|b| b.is_ascii_digit());
    code.split('-').count() == 5 && code.split('-').all(number)
}

#[cfg(test)]
mod tests {
    use super::*;

    struct Portfolio;
    impl PriceReads for Portfolio {
        fn rate_on(&self, _: Currency, _: Date) -> AppResult<Option<ExchangeRate>> {
            unreachable!()
        }
        fn needs_rates(&self) -> AppResult<bool> {
            Ok(true)
        }
        fn fund_checks(&self) -> AppResult<Vec<FundCheck>> {
            Ok(vec![FundCheck {
                id: "asset".into(),
                code: "1-2-3-4-5".into(),
                last: Some("2025-02-05".parse().unwrap()),
            }])
        }
    }

    #[test]
    fn the_rate_uses_the_start_and_funds_repeat_the_last_week() {
        let start = "2024-01-01".parse().unwrap();
        assert_eq!(
            wanted(&Portfolio, start).unwrap(),
            [
                (TRM_SOURCE.into(), None, start),
                ("asset".into(), Some("1-2-3-4-5".into()), "2025-01-29".parse().unwrap())
            ]
        );
    }
}
