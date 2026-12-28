use super::{Sqlite, known_currency};
use crate::error::{ApiError, ApiResult};
use jiff::civil::Date;
use keel_application::{
    error::AppResult,
    prices::{
        AssetCheck, AssetQuote, ExchangeRate, ExchangeRateInput, PriceReads, PriceSource,
        PriceWrites, Quotes, Source, Target,
    },
    region::RegionReads,
};
use keel_domain::money::{Currency, decimal::Decimal};
use rusqlite::params;

pub fn stored_date(text: &str) -> ApiResult<Date> {
    text.parse().map_err(|_| ApiError::Internal(format!("stored date: {text}")))
}

pub fn stored_decimal(text: &str) -> ApiResult<Decimal> {
    Decimal::parse(text).ok_or_else(|| ApiError::Internal(format!("stored decimal: {text}")))
}

/// Its two columns, from this one on.
pub fn stored_quote(f: &rusqlite::Row, at: usize) -> rusqlite::Result<Option<AssetQuote>> {
    let (plugin, code): (Option<String>, Option<String>) = (f.get(at)?, f.get(at + 1)?);
    Ok(plugin.zip(code).map(|(plugin, code)| AssetQuote { plugin, code }))
}

impl PriceReads for Sqlite<'_> {
    fn rate_on(&self, currency: Currency, date: Date) -> AppResult<Option<ExchangeRate>> {
        let main = self.region()?.currency;
        let row: Option<(String, String, String, bool)> = self.one(
            "SELECT date, rate, source,
                    coalesce((SELECT failed FROM price_checks WHERE source = ?4), 0)
             FROM currency_rates WHERE main = ?3 AND currency = ?1 AND date <= ?2
             ORDER BY date DESC LIMIT 1",
            params![
                currency.code(),
                date.to_string(),
                main.code(),
                Target::Rate { currency, main }.name()
            ],
            |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?)),
        )?;
        row.map(|(date, rate, source, failed)| {
            Ok(ExchangeRate {
                currency,
                date: stored_date(&date)?,
                rate: stored_decimal(&rate)?,
                source: PriceSource::from_code(&source),
                stale: failed,
            })
        })
        .transpose()
    }

    fn rated(&self) -> AppResult<Vec<Currency>> {
        let main = self.region()?.currency;
        let sql = "SELECT DISTINCT currency FROM currency_rates WHERE main = ?1";
        let codes: Vec<String> = self.many(sql, [main.code()], |f| f.get(0))?;
        let mut list =
            codes.iter().map(|k| known_currency(k)).collect::<AppResult<Vec<Currency>>>()?;
        // The most common one first.
        list.sort_by_key(|k| (*k != Currency::Usd, *k));
        Ok(list)
    }

    fn rate_checks(&self) -> AppResult<Vec<(Currency, Option<Date>)>> {
        let rows: Vec<(String, Option<String>)> = self.many(
            "SELECT DISTINCT a.currency, (SELECT max(date) FROM currency_rates r
               WHERE r.main = ?1 AND r.currency = a.currency AND r.source = 'official')
             FROM accounts a",
            [self.region()?.currency.code()],
            |f| Ok((f.get(0)?, f.get(1)?)),
        )?;
        rows.into_iter()
            .map(|(code, last)| {
                Ok((known_currency(&code)?, last.as_deref().map(stored_date).transpose()?))
            })
            .collect()
    }

    fn asset_checks(&self) -> AppResult<Vec<AssetCheck>> {
        type Row =
            (String, Option<String>, Option<AssetQuote>, String, Option<String>, Option<i64>);
        let rows: Vec<Row> = self.many(
            "SELECT a.id, a.fund_code, a.price_plugin, a.price_code, k.currency,
                (SELECT max(date) FROM asset_prices WHERE asset_id = a.id AND source = 'official'),
                (SELECT succeeded_at FROM price_checks WHERE source = a.id)
             FROM assets a JOIN accounts k ON k.id = a.account_id
             WHERE a.fund_code IS NOT NULL OR a.price_plugin IS NOT NULL",
            [],
            |f| Ok((f.get(0)?, f.get(1)?, stored_quote(f, 2)?, f.get(4)?, f.get(5)?, f.get(6)?)),
        )?;
        let mut checks = vec![];
        for (id, fund, quote, currency, last, answered) in rows {
            let source = match (fund, quote) {
                (Some(code), _) => Source::Fund(code),
                (None, Some(quote)) => Source::quote(quote, known_currency(&currency)?),
                (None, None) => continue,
            };
            let last = last.as_deref().map(stored_date).transpose()?;
            checks.push(AssetCheck { id, source, last, answered });
        }
        Ok(checks)
    }
}

impl PriceWrites for Sqlite<'_> {
    fn save_manual_rate(&self, d: &ExchangeRateInput) -> AppResult<()> {
        self.run(
            "INSERT INTO currency_rates (main, currency, date, rate, source)
             VALUES (?1, ?2, ?3, ?4, 'manual')
             ON CONFLICT DO UPDATE SET rate = excluded.rate, source = 'manual'",
            params![
                self.region()?.currency.code(),
                d.currency.code(),
                d.date.to_string(),
                d.rate.to_string()
            ],
        )?;

        Ok(())
    }
    fn save_official_prices(
        &self,
        target: &Target,
        found: Option<&Quotes>,
        now: i64,
    ) -> AppResult<()> {
        for (date, price) in found.into_iter().flatten() {
            let (date, price) = (date.to_string(), price.to_string());
            match target {
                Target::Rate { currency, main } => self.run(
                    "INSERT INTO currency_rates (main, currency, date, rate, source)
                     VALUES (?1, ?2, ?3, ?4, 'official')
                     ON CONFLICT DO UPDATE SET rate = excluded.rate WHERE source <> 'manual'",
                    params![main.code(), currency.code(), date, price],
                )?,
                // The asset may have been deleted meanwhile.
                Target::Asset(id) => self.run(
                    "INSERT INTO asset_prices SELECT id, ?2, ?3, 'official' FROM assets WHERE id = ?1
                     ON CONFLICT DO UPDATE SET price = excluded.price WHERE source <> 'manual'",
                    params![id, date, price],
                )?,
            };
        }
        self.run(
            "INSERT INTO price_checks VALUES (?1, ?2, ?3) ON CONFLICT DO UPDATE SET
           succeeded_at = coalesce(excluded.succeeded_at, succeeded_at), failed = excluded.failed",
            params![target.name(), found.is_some().then_some(now), found.is_none()],
        )?;
        Ok(())
    }
}
