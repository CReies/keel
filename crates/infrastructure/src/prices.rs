//! Public prices: the official dollar and the unit value of the funds. Only the public code of a
//! fund is sent. If a source fails, the last value known stays with its date.

use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::outgoing;
use crate::web::JsonBody;
use crate::{AppState, Hub, db::Db};
use axum::{Json, extract::Query};
use jiff::{ToSpan, civil::Date};
use keel_application::input::check_date;
use keel_domain::money::Currency;
use keel_domain::money::decimal::Decimal;
use keel_domain::text::normalize;
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize, de::DeserializeOwned};
use std::collections::{BTreeMap, HashMap};
use std::sync::{Arc, LazyLock, Mutex, PoisonError};
use std::time::Duration;
use tokio::sync::Notify;
use ts_rs::TS;

const TRM: &str = "32sa-8pi3";
const FUNDS: &str = "qhpu-8ixx";
/// Name the official dollar is noted with in `price_checks`.
const TRM_SOURCE: &str = "trm";
const EVERY: Duration = Duration::from_secs(6 * 3600);
const RETRY: Duration = Duration::from_secs(30 * 60);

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

/// The one in force on a day.
pub fn rate_on(c: &Connection, currency: Currency, date: Date) -> ApiResult<Option<ExchangeRate>> {
    let row: Option<(String, String, String, bool)> = c
        .prepare_cached(
            "SELECT date, rate, source,
                    coalesce((SELECT failed FROM price_checks WHERE source = 'trm'), 0)
             FROM exchange_rates WHERE currency = ?1 AND date <= ?2 ORDER BY date DESC LIMIT 1",
        )?
        .query_row(params![currency.code(), date.to_string()], |f| {
            Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?))
        })
        .optional()?;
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

pub fn stored_date(text: &str) -> ApiResult<Date> {
    text.parse().map_err(|_| ApiError::Internal(format!("stored date: {text}")))
}

pub fn stored_decimal(text: &str) -> ApiResult<Decimal> {
    Decimal::parse(text).ok_or_else(|| ApiError::Internal(format!("stored decimal: {text}")))
}

pub fn all_rates(c: &Connection, date: Date) -> ApiResult<Vec<ExchangeRate>> {
    let found = [Currency::Usd, Currency::Eur].map(|m| rate_on(c, m, date));
    Ok(found.into_iter().collect::<ApiResult<Vec<_>>>()?.into_iter().flatten().collect())
}

#[derive(Deserialize)]
pub struct RateQuery {
    date: Option<Date>,
}

pub async fn rates(e: AppState, Query(q): Query<RateQuery>) -> ApiResult<Json<Vec<ExchangeRate>>> {
    let date = q.date.unwrap_or(e.clock.today());
    e.db.read(move |c| Ok(Json(all_rates(c, date)?))).await
}

/// A typed rate is worth more than the official one of the same day.
pub async fn save_rate(
    e: AppState,
    JsonBody(d): JsonBody<ExchangeRateInput>,
) -> ApiResult<Json<Vec<ExchangeRate>>> {
    check_date(d.date)?;
    let today = e.clock.today();
    if d.currency == Currency::Cop || d.rate.is_zero() {
        return Err(ApiError::Invalid(ErrorCode::InvalidPrice));
    }
    if d.date > today {
        return Err(ApiError::Invalid(ErrorCode::FutureInvestment));
    }
    e.db.write(move |c| {
        c.execute(
            "INSERT INTO exchange_rates VALUES (?1, ?2, ?3, 'manual')
             ON CONFLICT DO UPDATE SET rate = excluded.rate, source = 'manual'",
            params![d.currency.code(), d.date.to_string(), d.rate.to_string()],
        )?;
        Ok(Json(all_rates(c, today)?))
    })
    .await
}

#[derive(Deserialize)]
pub struct FundQuery {
    text: String,
}

/// The whole public list, kept for a while: what is typed is searched here and never sent.
#[derive(Default)]
pub struct FundList(Mutex<Option<(i64, Arc<Vec<Fund>>)>>);

pub async fn search_funds(e: AppState, Query(q): Query<FundQuery>) -> ApiResult<Json<Vec<Fund>>> {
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
    let words: Vec<String> = normalize(&q.text).split_whitespace().map(str::to_owned).collect();
    let matches = |f: &&Fund| {
        let text = normalize(&format!("{} {}", f.name, f.entity));
        words.iter().all(|w| text.contains(w.as_str()))
    };
    Ok(Json(list.iter().filter(matches).take(60).cloned().collect()))
}

pub async fn refresh(e: AppState) -> ApiResult<Json<bool>> {
    Ok(Json(sync(&[e]).await?))
}

/// Asks for the prices when it starts, a few times a day and when something new needs one.
pub async fn watch(h: Hub, price_wanted: Arc<Notify>) {
    loop {
        let wait = match sync(&h.people().await).await {
            Ok(true) => EVERY,
            Ok(false) => RETRY,
            Err(x) => {
                tracing::error!(error = %x, "prices could not be saved");
                RETRY
            }
        };
        tokio::select! {
            () = tokio::time::sleep(wait) => {}
            () = price_wanted.notified() => {}
        }
    }
}

type Quotes = Vec<(Date, Decimal)>;

/// One public source: the dollar, or a fund by its code.
type Source = Option<String>;

/// What a database lacks: the name it has there, its source and since when.
fn wanted(c: &Connection, start: Date) -> ApiResult<Vec<(String, Source, Date)>> {
    let mut wanted = vec![];
    if c.prepare("SELECT 1 FROM accounts WHERE currency <> 'COP'")?.exists([])? {
        wanted.push((TRM_SOURCE.to_owned(), None, start));
    }
    let mut s = c.prepare(
        "SELECT a.id, a.fund_code,
                (SELECT max(date) FROM asset_prices WHERE asset_id = a.id AND source = 'official')
         FROM assets a WHERE a.fund_code IS NOT NULL",
    )?;
    let rows: Vec<(String, String, Option<String>)> =
        s.query_map([], |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?)))?.collect::<Result<_, _>>()?;
    for (id, code, last) in rows {
        let since = match last {
            Some(d) => stored_date(&d)?.saturating_sub(7.days()),
            None => start,
        };
        wanted.push((id, Some(code), since));
    }
    Ok(wanted)
}

/// Brings what is missing. `false` if a source did not answer. Each source is asked only once, no
/// matter how many people have it, and the question does not say who.
pub async fn sync(people: &[AppState]) -> ApiResult<bool> {
    let Some(first) = people.first() else { return Ok(true) };
    let Some(base) = first.config.prices.clone() else { return Ok(true) };
    let now = first.clock.seconds();
    // Prices are published late and corrected: the last days are asked for again.
    let start = first.clock.today().saturating_sub(400.days());
    let mut answered = true;
    let mut sources: BTreeMap<Source, (Date, Vec<(Db, String)>)> = BTreeMap::new();
    for e in people {
        let list = match e.db.read(move |c| wanted(c, start)).await {
            Ok(list) => list,
            Err(x) => {
                answered = false;
                tracing::error!(error = %x, "what is missing could not be read");
                continue;
            }
        };
        for (name, source, since) in list {
            let (from, places) = sources.entry(source).or_insert((since, vec![]));
            *from = since.min(*from);
            places.push((e.db.clone(), name));
        }
    }
    for (source, (since, places)) in sources {
        let base = base.clone();
        let found = in_thread(move || match source {
            Some(code) => fund_prices(&base, &code, since),
            None => trm(&base),
        })
        .await;
        if let Err(x) = &found {
            answered = false;
            tracing::warn!(error = %x, "a price source did not answer");
        }
        let found = found.ok().map(Arc::new);
        for (db, name) in places {
            let found = found.clone();
            if let Err(x) = db.write(move |c| save(c, &name, found.as_deref(), now)).await {
                answered = false;
                tracing::error!(error = %x, "prices could not be saved");
            }
        }
    }
    Ok(answered)
}

fn save(c: &Connection, source: &str, found: Option<&Quotes>, now: i64) -> ApiResult<()> {
    let sql = if source == TRM_SOURCE {
        "INSERT INTO exchange_rates SELECT 'USD', ?2, ?3, 'official' WHERE ?1 = 'trm'
         ON CONFLICT DO UPDATE SET rate = excluded.rate WHERE source <> 'manual'"
    } else {
        // The asset may have been deleted meanwhile.
        "INSERT INTO asset_prices SELECT id, ?2, ?3, 'official' FROM assets WHERE id = ?1
         ON CONFLICT DO UPDATE SET price = excluded.price WHERE source <> 'manual'"
    };
    for (date, price) in found.into_iter().flatten() {
        c.prepare_cached(sql)?.execute(params![source, date.to_string(), price.to_string()])?;
    }
    c.execute(
        "INSERT INTO price_checks VALUES (?1, ?2, ?3) ON CONFLICT DO UPDATE SET
           succeeded_at = coalesce(excluded.succeeded_at, succeeded_at), failed = excluded.failed",
        params![source, found.is_some().then_some(now), found.is_none()],
    )?;
    Ok(())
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

fn ask<T: DeserializeOwned>(base: &str, set: &str, query: &[(&str, &str)]) -> Result<T, String> {
    AGENT
        .get(format!("{base}/{set}.json"))
        .query_pairs(query.iter().copied())
        .call()
        .and_then(|mut r| r.body_mut().with_config().limit(8 * 1024 * 1024).read_json())
        .map_err(|e| e.to_string())
}

type Row = HashMap<String, String>;

fn field<'a>(row: &'a Row, name: &str) -> &'a str {
    row.get(name).map_or("", |v| v.trim())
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

fn trm(base: &str) -> Result<Quotes, String> {
    let query =
        [("$select", "valor,vigenciadesde"), ("$order", "vigenciadesde DESC"), ("$limit", "1000")];
    let rows: Vec<Row> = ask(base, TRM, &query)?;
    let quotes: Quotes =
        rows.iter().filter_map(|r| Some((day(r, "vigenciadesde")?, price(r, "valor")?))).collect();
    if quotes.is_empty() { Err("no rates in the answer".into()) } else { Ok(quotes) }
}

const KEY: [&str; 5] = [
    "tipo_entidad",
    "codigo_entidad",
    "codigo_negocio",
    "principal_compartimento",
    "tipo_participacion",
];

/// The five numbers that identify a participation, joined by hyphens.
pub fn is_fund_code(code: &str) -> bool {
    let number = |p: &str| (1..=12).contains(&p.len()) && p.bytes().all(|b| b.is_ascii_digit());
    code.split('-').count() == KEY.len() && code.split('-').all(number)
}

fn fund_prices(base: &str, code: &str, since: Date) -> Result<Quotes, String> {
    if !is_fund_code(code) {
        return Err("invalid fund code".into());
    }
    let key: Vec<String> =
        KEY.iter().zip(code.split('-')).map(|(name, v)| format!("{name}='{v}'")).collect();
    let filter = format!("{} AND fecha_corte>='{since}'", key.join(" AND "));
    let query = [
        ("$select", "fecha_corte,valor_unidad_operaciones"),
        ("$where", filter.as_str()),
        ("$order", "fecha_corte DESC"),
        ("$limit", "2000"),
    ];
    let rows: Vec<Row> = ask(base, FUNDS, &query)?;
    let quote = |r: &Row| Some((day(r, "fecha_corte")?, price(r, "valor_unidad_operaciones")?));
    Ok(rows.iter().filter_map(quote).collect())
}

fn fund_list(base: &str) -> Result<Vec<Fund>, String> {
    // The last days are incomplete until every entity reports: the fullest of the recent ones wins.
    let query = [
        ("$select", "fecha_corte,count(*) as n"),
        ("$group", "fecha_corte"),
        ("$order", "fecha_corte DESC"),
        ("$limit", "10"),
    ];
    let days: Vec<Row> = ask(base, FUNDS, &query)?;
    let count = |r: &Row| field(r, "n").parse::<u32>().unwrap_or(0);
    let fullest = days
        .iter()
        .filter_map(|r| Some((count(r), day(r, "fecha_corte")?)))
        .max()
        .ok_or("no days in the answer")?
        .1;
    let select =
        format!("{},nombre_entidad,nombre_patrimonio,valor_unidad_operaciones", KEY.join(","));
    let filter = format!("fecha_corte='{fullest}'");
    let query = [("$select", select.as_str()), ("$where", filter.as_str()), ("$limit", "5000")];
    let rows: Vec<Row> = ask(base, FUNDS, &query)?;
    let mut funds: Vec<Fund> = rows
        .iter()
        .filter_map(|r| {
            Some(Fund {
                code: KEY.map(|k| field(r, k)).join("-"),
                name: field(r, "nombre_patrimonio").to_owned(),
                entity: field(r, "nombre_entidad").to_owned(),
                participation: field(r, "tipo_participacion").to_owned(),
                price: price(r, "valor_unidad_operaciones")?,
                date: fullest,
            })
        })
        .filter(|f| is_fund_code(&f.code))
        .collect();
    funds.sort_by(|a, b| (&a.name, &a.code).cmp(&(&b.name, &b.code)));
    // The source repeats some rows.
    funds.dedup_by(|a, b| a.code == b.code);
    Ok(funds)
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
