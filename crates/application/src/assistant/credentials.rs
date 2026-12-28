use super::model::{Endpoint, Wire};
use super::services::is_local;
use super::settings::{ALLOWED, Active, AssistantInput, ModelPrice, Provider};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::vault::Vault;
pub const MODEL_KEY: &str = "assistant-model";
pub const VOICE_KEY: &str = "assistant-voice";

pub struct StoredSettings {
    pub provider: Provider,
    pub url: String,
    pub model: String,
    pub key: Option<String>,
    pub reads_images: bool,
    pub price: ModelPrice,
    pub voice_url: Option<String>,
    pub voice_model: Option<String>,
    pub voice_key: Option<String>,
    pub voice_price: i64,
    pub monthly_limit: i64,
    pub unlocked_month: Option<String>,
    pub keep_days: Option<u32>,
}

impl StoredSettings {
    pub fn stopped(&self, spent: i64, month: &str) -> bool {
        !self.is_free()
            && spent >= self.monthly_limit
            && self.unlocked_month.as_deref() != Some(month)
    }

    fn is_free(&self) -> bool {
        let price = self.price;
        let voice = if self.voice_url.is_some() { self.voice_price } else { 0 };
        [price.input, price.cached, price.output, voice].iter().all(|p| *p == 0)
    }

    pub fn active(&self, vault: &impl Vault) -> AppResult<Option<Active>> {
        let open = |purpose, sealed: &Option<String>| match sealed {
            Some(sealed) => vault.open(purpose, sealed),
            None => Ok(None),
        };
        let local = is_local(&self.url);
        let key = match open(MODEL_KEY, &self.key)? {
            Some(key) => key,
            None if local && self.key.is_none() => String::new(),
            None => return Ok(None),
        };
        let voice = match (&self.voice_url, &self.voice_model) {
            (Some(url), Some(model)) => {
                // One that cannot be read is not replaced by the other: it is of another service.
                let own = open(VOICE_KEY, &self.voice_key)?;
                let local = is_local(url);
                // The one of the model is not lent to another service.
                let lent = if origin(url) == origin(&self.url) { &key } else { "" };
                let key = if self.voice_key.is_some() { own } else { Some(lent.to_owned()) };
                key.map(|key| {
                    let (url, model) = (url.clone(), model.clone());
                    (Endpoint { wire: Wire::Chat, url, model, key, local }, self.voice_price)
                })
            }
            _ => None,
        };
        let wire = self.provider.wire();
        Ok(Some(Active {
            endpoint: Endpoint {
                wire,
                url: self.url.clone(),
                model: self.model.clone(),
                key,
                local,
            },
            reads_images: self.reads_images,
            price: self.price,
            voice,
        }))
    }
}

pub fn seal(
    vault: &impl Vault,
    purpose: &str,
    new: Option<String>,
    kept: Option<String>,
) -> AppResult<Option<String>> {
    match new.as_deref().map(str::trim) {
        None => Ok(kept),
        Some("") => Ok(None),
        // It travels in a header.
        Some(k) if k.len() <= 500 && k.bytes().all(|b| b.is_ascii_graphic()) => {
            vault.seal(purpose, k).map(Some)
        }
        Some(_) => Err(AppError::Invalid(ErrorCode::InvalidData)),
    }
}

pub fn validated_voice_price(d: &AssistantInput) -> AppResult<i64> {
    if !d.accepted {
        return Err(AppError::Invalid(ErrorCode::AssistantNotAccepted));
    }
    let amounts = [d.price.input, d.price.cached, d.price.output, d.monthly_limit];
    let voice_price = d.voice.as_ref().map_or(0, |v| v.price);
    if amounts.iter().chain([&voice_price]).any(|a| !(0..=1_000_000_000_000).contains(a))
        || d.keep_days.is_some_and(|n| !(1..=3650).contains(&n))
    {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }

    Ok(voice_price)
}

/// The scheme, host and port of an address without a user in it.
pub fn origin(url: &str) -> Option<String> {
    let (scheme, rest) = url.split_once("://")?;
    let host = rest.split(['/', '?', '#', '\\']).next()?;
    let clean = |b: u8| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'-' | b':');
    (!host.is_empty() && host.bytes().all(clean))
        .then(|| format!("{}://{}", scheme.to_lowercase(), host.to_lowercase()))
}

/// Only to the providers of the list: an address written by a user cannot reach the local network.
pub fn check_url(extra: &[String], url: &str) -> AppResult<String> {
    let url = url.trim().trim_end_matches('/');
    let allowed = origin(url).is_some_and(|o| {
        ALLOWED.contains(&o.as_str()) || extra.iter().any(|p| origin(p).as_ref() == Some(&o))
    });
    let plain = !url.contains(['?', '#', '\\', '@']) && !url.contains("..");
    if allowed && plain && url.len() <= 200 {
        Ok(url.to_owned())
    } else {
        Err(AppError::Invalid(ErrorCode::ProviderNotAllowed))
    }
}

pub fn check_model(model: &str) -> AppResult<String> {
    let model = model.trim();
    let clean = |b: u8| b.is_ascii_alphanumeric() || b"-_.:/@".contains(&b);
    if model.is_empty() || model.len() > 100 || !model.bytes().all(clean) {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }
    Ok(model.to_owned())
}
