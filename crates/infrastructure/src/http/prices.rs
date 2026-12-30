use crate::{
    AppState,
    error::{ApiError, ApiResult, ErrorCode},
    http::JsonBody,
    prices::{funds, sync},
};
use axum::{Json, extract::Query};
use jiff::{ToSpan, civil::Date};
use keel_application::{
    Database,
    prices::{self, AssetPrice, AssetQuote, ExchangeRate, ExchangeRateInput, Fund, PriceSource},
};
use keel_domain::money::Currency;
use serde::Deserialize;

#[derive(Deserialize)]
pub struct RateQuery {
    date: Option<Date>,
}

pub async fn rates(e: AppState, Query(q): Query<RateQuery>) -> ApiResult<Json<Vec<ExchangeRate>>> {
    let date = q.date.unwrap_or(e.clock.today());
    Ok(Json(e.finances().read(move |s| prices::all_rates(s, date)).await?))
}

pub async fn save_rate(
    e: AppState,
    JsonBody(d): JsonBody<ExchangeRateInput>,
) -> ApiResult<Json<Vec<ExchangeRate>>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| prices::save_rate(s, d, today)).await?))
}

#[derive(Deserialize)]
pub struct FundQuery {
    text: String,
}

pub async fn search_funds(e: AppState, Query(q): Query<FundQuery>) -> ApiResult<Json<Vec<Fund>>> {
    let list = funds(&e).await?;
    Ok(Json(prices::search(&list, &q.text)))
}

pub async fn refresh(e: AppState) -> ApiResult<Json<bool>> {
    Ok(Json(sync(&[e], true).await?))
}

#[derive(Deserialize)]
pub struct QuoteQuery {
    plugin: String,
    code: String,
    currency: Currency,
}

/// What a code is worth today, to know whether it is the right one before saving it.
pub async fn quote(e: AppState, Query(q): Query<QuoteQuery>) -> ApiResult<Json<AssetPrice>> {
    let quote = AssetQuote { plugin: q.plugin, code: q.code };
    quote.check()?;
    let today = e.clock.today();
    // What is published once a month also has one.
    let days = (today.saturating_sub(40.days()), today);
    let last = e.shelf.quotes(quote, q.currency, days).await?.pop();
    let (date, price) = last.ok_or(ApiError::Invalid(ErrorCode::QuoteNotFound))?;
    Ok(Json(AssetPrice { date, price, source: PriceSource::Official }))
}
