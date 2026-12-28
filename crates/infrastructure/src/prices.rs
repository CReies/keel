//! Public prices: the official dollar, the other currencies, the unit value of the funds and what the
//! plugins ask for. Only the public code of something, or those of two currencies, is sent. If a source fails, the last value
//! known stays with its date.

mod frankfurter;
mod funds;
mod trm;
mod watch;

use crate::config::PluginSites;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::outgoing;
use crate::plugins::Shelf;
pub use crate::sqlite::{stored_date, stored_decimal};
use crate::{AppState, sqlite::Sqlite};
use funds::{fund_list, fund_prices};
use jiff::civil::Date;
use keel_application::prices::{self, AssetQuote, Fund, PriceFeed, PriceReads, Quotes, Source};
pub use keel_application::prices::{ExchangeRate, PriceSource, is_fund_code};
use keel_domain::money::{Currency, decimal::Decimal};
use rusqlite::Connection;
use serde::de::DeserializeOwned;
use std::collections::HashMap;
use std::sync::{Arc, LazyLock, Mutex, PoisonError};
use std::time::Duration;
use trm::trm;
pub use watch::{sync, watch};

const EVERY: Duration = Duration::from_secs(6 * 3600);

pub fn rate_on(c: &Connection, currency: Currency, date: Date) -> ApiResult<Option<ExchangeRate>> {
    Ok(Sqlite(c).rate_on(currency, date)?)
}

pub fn all_rates(c: &Connection, date: Date) -> ApiResult<Vec<ExchangeRate>> {
    Ok(prices::all_rates(&Sqlite(c), date)?)
}

/// Each source answers somewhere, or is turned off.
struct Feed {
    prices: Option<String>,
    rates: Option<String>,
    shelf: Shelf,
    today: Date,
}

impl Feed {
    fn of(e: &AppState) -> Self {
        Self {
            prices: e.config.prices.clone(),
            rates: e.config.rates.clone(),
            shelf: e.shelf.clone(),
            today: e.clock.today(),
        }
    }

    fn place(&self, source: &Source) -> Option<&String> {
        if matches!(source, Source::Pair(..)) { self.rates.as_ref() } else { self.prices.as_ref() }
    }
}

impl PriceFeed for Feed {
    fn has(&self, source: &Source) -> bool {
        match source {
            Source::Quote { .. } => self.shelf.sites != PluginSites::Off,
            _ => self.place(source).is_some(),
        }
    }

    async fn quotes(
        &self,
        source: Source,
        since: Date,
    ) -> keel_application::error::AppResult<Quotes> {
        if let Source::Quote { plugin, code, currency } = source {
            let quote = AssetQuote { plugin, code };
            return Ok(self.shelf.quotes(quote, currency, (since, self.today)).await?);
        }
        let base =
            self.place(&source).cloned().ok_or(ApiError::Invalid(ErrorCode::PricesUnavailable))?;
        Ok(in_thread(move || match source {
            Source::Fund(code) => fund_prices(&base, &code, since),
            Source::Pair(currency, main) => frankfurter::rates(&base, currency, main, since),
            Source::Trm | Source::Quote { .. } => trm(&base),
        })
        .await?)
    }
}

/// The whole public list, kept for a while: what is typed is searched here and never sent.
#[derive(Default)]
pub struct FundList(Mutex<Option<(i64, Arc<Vec<Fund>>)>>);

pub async fn funds(e: &AppState) -> ApiResult<Arc<Vec<Fund>>> {
    let now = e.clock.seconds();
    let saved = e.funds.0.lock().unwrap_or_else(PoisonError::into_inner).clone();
    let list = match saved {
        Some((at, list)) if now - at < EVERY.as_secs().cast_signed() => list,
        _ => {
            let base =
                e.config.prices.clone().ok_or(ApiError::Invalid(ErrorCode::PricesUnavailable))?;
            let list = Arc::new(in_thread(move || fund_list(&base)).await?);
            *e.funds.0.lock().unwrap_or_else(PoisonError::into_inner) = Some((now, list.clone()));
            list
        }
    };

    Ok(list)
}

async fn in_thread<T: Send + 'static>(
    f: impl FnOnce() -> Result<T, String> + Send + 'static,
) -> ApiResult<T> {
    tokio::task::spawn_blocking(f).await.map_err(|e| ApiError::Internal(e.to_string()))?.map_err(
        |detail| {
            tracing::debug!(%detail, "price source");
            ApiError::Invalid(ErrorCode::PricesUnavailable)
        },
    )
}

static AGENT: LazyLock<ureq::Agent> = LazyLock::new(|| {
    ureq::Agent::config_builder()
        .tls_config(outgoing::tls())
        .timeout_global(Some(Duration::from_secs(25)))
        .user_agent("finance-client")
        .build()
        .into()
});

fn ask<T: DeserializeOwned>(url: String, query: &[(&str, &str)]) -> Result<T, String> {
    AGENT
        .get(url)
        .query_pairs(query.iter().copied())
        .call()
        .and_then(|mut r| r.body_mut().with_config().limit(8 * 1024 * 1024).read_json())
        .map_err(|e| e.to_string())
}

type Row = HashMap<String, String>;

fn field<'a>(row: &'a Row, name: &str) -> &'a str {
    row.get(name).map_or("", |v| v.trim())
}

/// The source keeps the quotes and dashes of the old Windows encoding as control characters.
fn text(row: &Row, name: &str) -> String {
    let readable = |c: char| match c {
        '\u{85}' => '…',
        '\u{91}' => '‘',
        '\u{92}' => '’',
        '\u{93}' => '“',
        '\u{94}' => '”',
        '\u{95}' => '•',
        '\u{96}' => '–',
        '\u{97}' => '—',
        c if c.is_control() => ' ',
        c => c,
    };
    let clean: String = field(row, name).chars().map(readable).collect();
    clean.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn day(row: &Row, name: &str) -> Option<Date> {
    field(row, name).get(..10)?.parse().ok()
}

/// What the source publishes, cut to the decimals that are kept.
fn price(row: &Row, name: &str) -> Option<Decimal> {
    let (integer, fraction) = field(row, name).split_once('.').unwrap_or((field(row, name), ""));
    let fraction = fraction.get(..8).unwrap_or(fraction);
    Decimal::parse(&format!("{integer}.{fraction}")).filter(|p| !p.is_zero())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_accepts_codes_made_of_numbers() {
        assert!(is_fund_code("85-14-133954-1-401"));
        for code in ["", "85-14-133954-1", "85-14-1' OR 1=1-1-401", "85-14--1-401"] {
            assert!(!is_fund_code(code), "{code}");
        }
    }

    #[test]
    fn cuts_prices_that_come_with_too_many_decimals() {
        let row = |v: &str| Row::from([("p".to_owned(), v.to_owned())]);
        assert_eq!(price(&row("2345.6789121234"), "p").unwrap().to_string(), "2345.67891212");
        assert_eq!(price(&row("3450"), "p").unwrap().to_string(), "3450");
        for bad in ["", "0", "0.000000", "-3", "N/A"] {
            assert!(price(&row(bad), "p").is_none(), "{bad}");
        }
    }
}
