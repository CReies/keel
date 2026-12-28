//! Asks for a price with a plugin: it says the address, Keel asks it and gives it the answer.

use super::sandbox::Sandbox;
use super::sites::{Silence, ask};
use super::{Shelf, needs};
use crate::db::in_thread;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use jiff::civil::Date;
use keel_application::plugins::{
    Installed,
    prices::{has_prices, purpose},
};
use keel_application::prices::{AssetQuote, Quotes};
use keel_domain::money::{Currency, decimal::Decimal};
use keel_domain::plugins::prices::PriceSource;
use keel_domain::plugins::quotes::{Address, PriceFlaw, Question, ReadPrices};

/// What a plugin could not do, for whoever makes it.
#[derive(Debug, thiserror::Error)]
pub enum Failure {
    #[error("{0}")]
    Broken(String),
    #[error("it asks for an address that is not of the sites in plugin.json: {0}")]
    OtherSite(String),
    #[error(transparent)]
    Prices(#[from] PriceFlaw),
}

/// The address that it asks for, if it understands the code.
pub fn address(
    sandbox: &Sandbox,
    source: &PriceSource,
    q: &Question,
) -> Result<Option<String>, Failure> {
    let answer = sandbox.price_request(q).map_err(Failure::Broken)?;
    let address: Option<Address> = serde_json::from_slice(&answer)
        .map_err(|e| Failure::Broken(format!("the answer is not an address: {e}")))?;
    let Some(Address { url }) = address else { return Ok(None) };
    if source.site_of(&url).is_none() {
        return Err(Failure::OtherSite(url.chars().take(200).collect()));
    }
    Ok(Some(url))
}

/// What it understands of what the site answered.
pub fn prices(
    sandbox: &Sandbox,
    q: &Question,
    body: &[u8],
    currency: Option<Currency>,
) -> Result<Option<Vec<(Date, Decimal)>>, Failure> {
    let answer = sandbox.read_prices(q, body).map_err(Failure::Broken)?;
    let read: Option<ReadPrices> = serde_json::from_slice(&answer)
        .map_err(|e| Failure::Broken(format!("the answer does not have prices: {e}")))?;
    Ok(read.map(|r| r.check(q, currency)).transpose()?)
}

impl From<Failure> for ApiError {
    fn from(f: Failure) -> Self {
        match f {
            Failure::Prices(PriceFlaw::Currency(currency)) => {
                Self::Invalid(ErrorCode::QuoteCurrency { currency })
            }
            _ => Self::Invalid(ErrorCode::PricesUnavailable),
        }
    }
}

impl From<Silence> for ApiError {
    fn from(s: Silence) -> Self {
        Self::Invalid(match s {
            Silence::Status(401 | 403) => ErrorCode::PluginKeyRejected,
            Silence::Status(404) => ErrorCode::QuoteNotFound,
            _ => ErrorCode::PricesUnavailable,
        })
    }
}

impl Shelf {
    pub async fn has_prices(&self, id: &str) -> ApiResult<bool> {
        let id = id.to_owned();
        self.system.read(move |c| Ok(has_prices(&Sqlite(c), &id)?)).await
    }

    /// The plugin and the site only find out the code and the days.
    pub async fn quotes(
        &self,
        quote: AssetQuote,
        currency: Currency,
        (from, to): (Date, Date),
    ) -> ApiResult<Quotes> {
        let AssetQuote { plugin: id, code } = quote;
        let found = self.system.read(move |c| Ok(Sqlite(c).plugin(&id)?)).await?;
        let (plugin, wasm) = found.ok_or(ApiError::NotFound(ErrorCode::PluginNotFound))?;
        let shelf = self.clone();
        in_thread(move || {
            let id = plugin.manifest.id.clone();
            let q = Question { code, from, to };
            // Neither the code nor the address: they would say what someone has.
            shelf.ask(&plugin, &wasm, &q, currency).inspect_err(|e| {
                tracing::warn!(plugin = %id, reason = ?e, "a plugin did not bring its price");
            })
        })
        .await
    }

    fn ask(
        &self,
        plugin: &Installed,
        wasm: &[u8],
        q: &Question,
        currency: Currency,
    ) -> ApiResult<Quotes> {
        let not_found = || ApiError::Invalid(ErrorCode::QuoteNotFound);
        let source = plugin.manifest.prices.as_ref().ok_or_else(not_found)?;
        let sandbox = Sandbox::open(wasm, &needs(&plugin.manifest))
            .map_err(|e| Failure::Broken(e.to_string()))?;
        let url = address(&sandbox, source, q).inspect_err(log)?.ok_or_else(not_found)?;
        let key = match (&source.key, self.key(plugin)?) {
            (None, _) => None,
            (Some(place), Some(key)) => Some((place, key)),
            (Some(_), None) => return Err(ApiError::Conflict(ErrorCode::PluginKeyMissing)),
        };
        let key = key.as_ref().map(|(place, key)| (*place, key.as_str()));
        let body = ask(&self.sites, &url, key).inspect_err(|e| {
            tracing::warn!(site = source.site_of(&url), reason = ?e, "a site did not answer");
        })?;
        let found = prices(&sandbox, q, &body, Some(currency)).inspect_err(log)?;
        found.filter(|list| !list.is_empty()).ok_or_else(not_found)
    }

    fn key(&self, plugin: &Installed) -> ApiResult<Option<String>> {
        let Some(sealed) = &plugin.key else { return Ok(None) };
        self.secrets.open(&purpose(&plugin.manifest.id), sealed)
    }
}

/// What kind of thing went wrong, without what was asked for.
fn log(f: &Failure) {
    let reason = match f {
        Failure::Broken(reason) => reason.clone(),
        Failure::OtherSite(_) => "it asks for an address of another site".into(),
        Failure::Prices(flaw) => flaw.to_string(),
    };
    tracing::warn!(%reason, "a plugin of prices failed");
}
