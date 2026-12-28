//! What has to be asked for, to whom and since when.

use super::{AssetCheck, AssetQuote, PriceReads};
use crate::error::AppResult;
use crate::region::RegionReads;
use jiff::{ToSpan, civil::Date};
use keel_domain::money::{Currency, decimal::Decimal};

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
    /// By what a plugin knows, in the currency of the asset.
    Quote { plugin: String, code: String, currency: Currency },
}

impl Source {
    pub fn quote(quote: AssetQuote, currency: Currency) -> Self {
        Self::Quote { plugin: quote.plugin, code: quote.code, currency }
    }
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
    pub answered: Option<i64>,
}

/// The free sites count how many times they are asked.
const ENOUGH: i64 = 5 * 3600;

impl Wanted {
    /// Whether it can wait for the next round.
    pub fn is_recent(&self, now: i64) -> bool {
        matches!(self.source, Source::Quote { .. })
            && self.answered.is_some_and(|at| now - at < ENOUGH)
    }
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
        let target = Target::Rate { currency, main };
        wanted.push(Wanted { target, source, since, answered: None });
    }
    for AssetCheck { id, source, last, answered } in c.asset_checks()? {
        wanted.push(Wanted { target: Target::Asset(id), source, since: again(last), answered });
    }
    Ok(wanted)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::prices::ExchangeRate;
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
        fn asset_checks(&self) -> AppResult<Vec<AssetCheck>> {
            Ok(vec![AssetCheck {
                id: "asset".into(),
                source: Source::Fund("1-2-3-4-5".into()),
                last: Some("2025-02-05".parse().unwrap()),
                answered: None,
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
    fn what_a_plugin_brought_a_while_ago_waits() {
        let quote = AssetQuote { plugin: "demo".into(), code: "DEMO".into() };
        let of = |source, answered| Wanted {
            target: Target::Asset("asset".into()),
            source,
            since: "2025-01-01".parse().unwrap(),
            answered,
        };
        let quote = Source::quote(quote, Currency::Usd);
        let now = 100 * ENOUGH;
        assert!(of(quote.clone(), Some(now - ENOUGH + 1)).is_recent(now));
        assert!(!of(quote.clone(), Some(now - ENOUGH)).is_recent(now));
        assert!(!of(quote, None).is_recent(now));
        assert!(!of(Source::Fund("1-2-3-4-5".into()), Some(now)).is_recent(now));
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
