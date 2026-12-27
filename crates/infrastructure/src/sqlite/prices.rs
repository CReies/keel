use super::Sqlite;
use crate::error::{ApiError, ApiResult};
use jiff::civil::Date;
use keel_application::{
    error::AppResult,
    prices::{
        ExchangeRate, ExchangeRateInput, FundCheck, PriceReads, PriceSource, PriceWrites, Quotes,
        TRM_SOURCE,
    },
};
use keel_domain::money::{Currency, decimal::Decimal};
use rusqlite::params;

pub fn stored_date(text: &str) -> ApiResult<Date> {
    text.parse().map_err(|_| ApiError::Internal(format!("stored date: {text}")))
}

pub fn stored_decimal(text: &str) -> ApiResult<Decimal> {
    Decimal::parse(text).ok_or_else(|| ApiError::Internal(format!("stored decimal: {text}")))
}

impl PriceReads for Sqlite<'_> {
    fn rate_on(&self, currency: Currency, date: Date) -> AppResult<Option<ExchangeRate>> {
        let row: Option<(String, String, String, bool)> = self.one(
            "SELECT date, rate, source,
                    coalesce((SELECT failed FROM price_checks WHERE source = 'trm'), 0)
             FROM exchange_rates WHERE currency = ?1 AND date <= ?2 ORDER BY date DESC LIMIT 1",
            params![currency.code(), date.to_string()],
            |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?)),
        )?;
        row.map(|(date, rate, source, failed)| {
            Ok(ExchangeRate {
                currency,
                date: stored_date(&date)?,
                rate: stored_decimal(&rate)?,
                source: PriceSource::from_code(&source),
                stale: failed && currency == Currency::Usd,
            })
        })
        .transpose()
    }

    fn needs_rates(&self) -> AppResult<bool> {
        self.exists("SELECT 1 FROM accounts WHERE currency <> 'COP'", [])
    }
    fn fund_checks(&self) -> AppResult<Vec<FundCheck>> {
        let rows: Vec<(String, String, Option<String>)> = self.many(
            "SELECT a.id, a.fund_code,
                (SELECT max(date) FROM asset_prices WHERE asset_id = a.id AND source = 'official')
         FROM assets a WHERE a.fund_code IS NOT NULL",
            [],
            |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?)),
        )?;
        rows.into_iter()
            .map(|(id, code, last)| {
                Ok(FundCheck { id, code, last: last.as_deref().map(stored_date).transpose()? })
            })
            .collect()
    }
}

impl PriceWrites for Sqlite<'_> {
    fn save_manual_rate(&self, d: &ExchangeRateInput) -> AppResult<()> {
        self.run(
            "INSERT INTO exchange_rates VALUES (?1, ?2, ?3, 'manual')
             ON CONFLICT DO UPDATE SET rate = excluded.rate, source = 'manual'",
            params![d.currency.code(), d.date.to_string(), d.rate.to_string()],
        )?;

        Ok(())
    }
    fn save_official_prices(
        &self,
        source: &str,
        found: Option<&Quotes>,
        now: i64,
    ) -> AppResult<()> {
        let sql = if source == TRM_SOURCE {
            "INSERT INTO exchange_rates SELECT 'USD', ?2, ?3, 'official' WHERE ?1 = 'trm'
         ON CONFLICT DO UPDATE SET rate = excluded.rate WHERE source <> 'manual'"
        } else {
            // The asset may have been deleted meanwhile.
            "INSERT INTO asset_prices SELECT id, ?2, ?3, 'official' FROM assets WHERE id = ?1
         ON CONFLICT DO UPDATE SET price = excluded.price WHERE source <> 'manual'"
        };
        for (date, price) in found.into_iter().flatten() {
            self.run(sql, params![source, date.to_string(), price.to_string()])?;
        }
        self.run(
            "INSERT INTO price_checks VALUES (?1, ?2, ?3) ON CONFLICT DO UPDATE SET
           succeeded_at = coalesce(excluded.succeeded_at, succeeded_at), failed = excluded.failed",
            params![source, found.is_some().then_some(now), found.is_none()],
        )?;
        Ok(())
    }
}
