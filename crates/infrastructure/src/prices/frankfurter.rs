//! The rates between any two currencies, from the central banks: https://frankfurter.dev

use super::{Quotes, ask};
use jiff::civil::Date;
use keel_domain::money::{Currency, decimal::Decimal};
use serde::Deserialize;

#[derive(Deserialize)]
struct Row {
    date: Date,
    rate: f64,
}

pub(super) fn rates(
    base: &str,
    currency: Currency,
    main: Currency,
    since: Date,
) -> Result<Quotes, String> {
    let since = since.to_string();
    let query = [("base", currency.code()), ("quotes", main.code()), ("from", &since)];
    let rows: Vec<Row> = ask(format!("{base}/v2/rates"), &query)?;
    let quotes: Quotes = rows
        .iter()
        // The number is only written down, with the decimals that are kept.
        .filter_map(|r| Some((r.date, Decimal::parse(&format!("{:.8}", r.rate))?)))
        .filter(|(_, rate)| !rate.is_zero())
        .collect();
    if quotes.is_empty() { Err("no rates in the answer".into()) } else { Ok(quotes) }
}
