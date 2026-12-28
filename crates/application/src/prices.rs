//! Public prices: the official dollar, the other currencies and the unit value of the funds. Only
//! the public code of a fund, or those of two currencies, is sent. If a source fails, the last value
//! known stays with its date.

use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use crate::region::RegionReads;
use jiff::{ToSpan, civil::Date};
use keel_domain::{
    money::{Currency, decimal::Decimal},
    text::normalize,
};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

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
    /// How much of the main currency each unit is.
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

/// Something asked for once, no matter how many people need it.
#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord)]
pub enum Source {
    /// The official dollar of Colombia: pesos for each one.
    Trm,
    /// How much of the second currency each unit of the first one is.
    Pair(Currency, Currency),
    /// By its public code.
    Fund(String),
}

/// Where the answer of a source is kept.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Target {
    Rate {
        currency: Currency,
        main: Currency,
    },
    /// By its identifier.
    Asset(String),
}

impl Target {
    /// How it is noted in `price_checks`.
    pub fn name(&self) -> String {
        match self {
            Self::Rate { currency, main } => match rate_source(*currency, *main) {
                Source::Trm => "trm".into(),
                _ => format!("{}/{}", currency.code(), main.code()),
            },
            Self::Asset(id) => id.clone(),
        }
    }

    /// The official dollar is of pesos: for whoever counts in dollars, it is turned around.
    pub fn fit(&self, quotes: &Quotes) -> Quotes {
        match self {
            Self::Rate { currency: Currency::Cop, main: Currency::Usd } => {
                quotes.iter().filter_map(|(date, rate)| Some((*date, rate.inverse()?))).collect()
            }
            _ => quotes.clone(),
        }
    }
}

fn rate_source(currency: Currency, main: Currency) -> Source {
    match (currency, main) {
        (Currency::Usd, Currency::Cop) | (Currency::Cop, Currency::Usd) => Source::Trm,
        _ => Source::Pair(currency, main),
    }
}

pub struct Wanted {
    pub target: Target,
    pub source: Source,
    pub since: Date,
}

pub struct FundCheck {
    pub id: String,
    pub code: String,
    pub last: Option<Date>,
}

pub trait PriceReads {
    /// In the main currency.
    fn rate_on(&self, currency: Currency, date: Date) -> AppResult<Option<ExchangeRate>>;
    /// The currencies with some rate in the main one.
    fn rated(&self) -> AppResult<Vec<Currency>>;
    /// The currencies of the accounts, and the day of the last official rate of each.
    fn rate_checks(&self) -> AppResult<Vec<(Currency, Option<Date>)>>;
    fn fund_checks(&self) -> AppResult<Vec<FundCheck>>;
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

/// What a database lacks, and since when.
pub fn wanted(c: &(impl PriceReads + RegionReads + ?Sized), start: Date) -> AppResult<Vec<Wanted>> {
    let main = c.region()?.currency;
    // The last days are asked for again: prices are published late and corrected.
    let again = |last: Option<Date>| last.map_or(start, |date| date.saturating_sub(7.days()));
    let mut wanted = vec![];
    for (currency, last) in c.rate_checks()?.into_iter().filter(|(k, _)| *k != main) {
        let source = rate_source(currency, main);
        let since = if source == Source::Trm { start } else { again(last) };
        wanted.push(Wanted { target: Target::Rate { currency, main }, source, since });
    }
    for FundCheck { id, code, last } in c.fund_checks()? {
        let source = Source::Fund(code);
        wanted.push(Wanted { target: Target::Asset(id), source, since: again(last) });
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
    use crate::region::Region;

    struct Portfolio(Currency);
    impl RegionReads for Portfolio {
        fn chosen_region(&self) -> AppResult<Option<Region>> {
            Ok(Some(Region { currency: self.0, ..Region::default() }))
        }
    }
    impl PriceReads for Portfolio {
        fn rate_on(&self, _: Currency, _: Date) -> AppResult<Option<ExchangeRate>> {
            unreachable!()
        }
        fn rated(&self) -> AppResult<Vec<Currency>> {
            unreachable!()
        }
        fn rate_checks(&self) -> AppResult<Vec<(Currency, Option<Date>)>> {
            let last = Some("2025-02-05".parse().unwrap());
            Ok(vec![(Currency::Cop, last), (Currency::Eur, last), (Currency::Usd, last)])
        }
        fn fund_checks(&self) -> AppResult<Vec<FundCheck>> {
            Ok(vec![FundCheck {
                id: "asset".into(),
                code: "1-2-3-4-5".into(),
                last: Some("2025-02-05".parse().unwrap()),
            }])
        }
    }

    fn asked(main: Currency) -> Vec<(String, Source, String)> {
        let list = wanted(&Portfolio(main), "2024-01-01".parse().unwrap()).unwrap();
        list.into_iter().map(|w| (w.target.name(), w.source, w.since.to_string())).collect()
    }

    #[test]
    fn the_official_dollar_uses_the_start_and_the_rest_repeat_the_last_week() {
        assert_eq!(
            asked(Currency::Cop),
            [
                (
                    "EUR/COP".into(),
                    Source::Pair(Currency::Eur, Currency::Cop),
                    "2025-01-29".to_owned()
                ),
                ("trm".into(), Source::Trm, "2024-01-01".into()),
                ("asset".into(), Source::Fund("1-2-3-4-5".into()), "2025-01-29".into())
            ]
        );
    }

    #[test]
    fn the_official_dollar_is_turned_around_for_whoever_counts_in_dollars() {
        assert_eq!(asked(Currency::Usd)[0].1, Source::Trm);
        let quotes = vec![("2025-01-01".parse().unwrap(), Decimal::parse("4000").unwrap())];
        let fit = |currency, main| Target::Rate { currency, main }.fit(&quotes)[0].1.to_string();
        assert_eq!(fit(Currency::Cop, Currency::Usd), "0.00025");
        assert_eq!(fit(Currency::Usd, Currency::Cop), "4000");
    }
}
