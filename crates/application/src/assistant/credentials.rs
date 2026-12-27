use super::model::{Endpoint, Wire};
use super::settings::{Active, AssistantInput, ModelPrice, Provider};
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
        spent >= self.monthly_limit && self.unlocked_month.as_deref() != Some(month)
    }

    pub fn active(&self, vault: &impl Vault) -> AppResult<Option<Active>> {
        let open = |purpose, sealed: &Option<String>| match sealed {
            Some(sealed) => vault.open(purpose, sealed),
            None => Ok(None),
        };
        let Some(key) = open(MODEL_KEY, &self.key)? else { return Ok(None) };
        let voice = match (&self.voice_url, &self.voice_model) {
            (Some(url), Some(model)) => {
                // One that cannot be read is not replaced by the other: it is of another service.
                let own = open(VOICE_KEY, &self.voice_key)?;
                let key = if self.voice_key.is_some() { own } else { Some(key.clone()) };
                key.map(|key| {
                    let (url, model) = (url.clone(), model.clone());
                    (Endpoint { wire: Wire::Chat, url, model, key }, self.voice_price)
                })
            }
            _ => None,
        };
        let wire = self.provider.wire();
        Ok(Some(Active {
            endpoint: Endpoint { wire, url: self.url.clone(), model: self.model.clone(), key },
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
