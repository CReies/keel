//! What a plugin is asked about a price and what it answers. It is not believed either.

use crate::money::Currency;
use crate::money::decimal::Decimal;
use jiff::civil::Date;
use serde::{Deserialize, Serialize};
use thiserror::Error;

const MAX_PRICES: usize = 10_000;

/// Everything that a plugin finds out: what it is and between which days. Never how much there is.
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Question {
    pub code: String,
    pub from: Date,
    pub to: Date,
}

/// What to ask the site.
#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
pub struct Address {
    pub url: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
pub struct ReadPrices {
    /// The one they are in, if the site says it.
    #[serde(default)]
    pub currency: Option<String>,
    pub prices: Vec<ReadPrice>,
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
pub struct ReadPrice {
    pub date: Date,
    pub price: Decimal,
}

#[derive(Debug, Clone, PartialEq, Eq, Error)]
pub enum PriceFlaw {
    #[error("the prices are in {0}, which is another currency")]
    Currency(String),
    #[error("there are more than {MAX_PRICES} prices")]
    TooMany,
    #[error("the price of {0} is zero")]
    Zero(Date),
}

impl ReadPrices {
    /// Those of the days that were asked for, in order. `currency` is the one of the asset.
    pub fn check(
        self,
        q: &Question,
        currency: Option<Currency>,
    ) -> Result<Vec<(Date, Decimal)>, PriceFlaw> {
        if let (Some(said), Some(own)) = (&self.currency, currency)
            && said != own.code()
        {
            return Err(PriceFlaw::Currency(said.chars().take(10).collect()));
        }
        if self.prices.len() > MAX_PRICES {
            return Err(PriceFlaw::TooMany);
        }
        let asked = self.prices.into_iter().filter(|p| (q.from..=q.to).contains(&p.date));
        let mut prices: Vec<(Date, Decimal)> = asked.map(|p| (p.date, p.price)).collect();
        if let Some((date, _)) = prices.iter().find(|(_, price)| price.is_zero()) {
            return Err(PriceFlaw::Zero(*date));
        }
        prices.sort_by_key(|(date, _)| *date);
        Ok(prices)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;
    use serde_json::json;

    fn check(answer: serde_json::Value) -> Result<Vec<(Date, Decimal)>, PriceFlaw> {
        let (from, to) = (date(2027, 1, 1), date(2027, 1, 31));
        let q = Question { code: "DEMO".into(), from, to };
        serde_json::from_value::<ReadPrices>(answer).unwrap().check(&q, Some(Currency::Usd))
    }

    #[test]
    fn keeps_the_days_that_were_asked_for() {
        let price = |day: &str, price: &str| json!({ "date": day, "price": price });
        let list =
            [price("2027-01-04", "12.5"), price("2027-01-02", "12"), price("2026-12-31", "9")];
        let found = check(json!({ "currency": "USD", "prices": list })).unwrap();
        let found: Vec<_> = found.iter().map(|(d, p)| (d.day(), p.to_string())).collect();
        assert_eq!(found, [(2, "12".to_owned()), (4, "12.5".to_owned())]);
        assert_eq!(check(json!({ "prices": [] })), Ok(vec![]));
    }

    #[test]
    fn another_currency_or_a_price_of_zero_is_not_taken() {
        let price = json!({ "date": "2027-01-04", "price": "0" });
        assert_eq!(check(json!({ "prices": [price] })), Err(PriceFlaw::Zero(date(2027, 1, 4))));
        let other = check(json!({ "currency": "GBP", "prices": [] }));
        assert_eq!(other, Err(PriceFlaw::Currency("GBP".into())));
    }
}
