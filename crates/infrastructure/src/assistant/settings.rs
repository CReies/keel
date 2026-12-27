//! Which model the assistant uses, with whose key and up to how much.

use super::provider::{Endpoint, Wire};
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::web::JsonBody;
use axum::Json;

pub use keel_application::assistant::settings::*;
use rusqlite::{Connection, OptionalExtension, params};

const MODEL_KEY: &str = "assistant-model";
const VOICE_KEY: &str = "assistant-voice";

struct Row {
    provider: Provider,
    url: String,
    model: String,
    key: Option<String>,
    reads_images: bool,
    price: ModelPrice,
    voice_url: Option<String>,
    voice_model: Option<String>,
    voice_key: Option<String>,
    voice_price: i64,
    monthly_limit: i64,
    unlocked_month: Option<String>,
    keep_days: Option<u32>,
}

fn row(c: &Connection) -> ApiResult<Option<Row>> {
    Ok(c.query_row(
        "SELECT provider, url, model, key, reads_images, input_price, cached_price, output_price,
                voice_url, voice_model, voice_key, voice_price, monthly_limit, unlocked_month, keep_days
         FROM assistant",
        [],
        |f| {
            Ok(Row {
                provider: Provider::from_code(f.get_ref(0)?.as_str()?)
                    .ok_or(rusqlite::Error::InvalidQuery)?,
                url: f.get(1)?,
                model: f.get(2)?,
                key: f.get(3)?,
                reads_images: f.get(4)?,
                price: ModelPrice { input: f.get(5)?, cached: f.get(6)?, output: f.get(7)? },
                voice_url: f.get(8)?,
                voice_model: f.get(9)?,
                voice_key: f.get(10)?,
                voice_price: f.get(11)?,
                monthly_limit: f.get(12)?,
                unlocked_month: f.get(13)?,
                keep_days: f.get(14)?,
            })
        },
    )
    .optional()?)
}

fn spent(c: &Connection, month: &str) -> ApiResult<i64> {
    let sql = "SELECT coalesce(sum(cost), 0) FROM assistant_usage WHERE month = ?1";
    Ok(c.query_row(sql, [month], |f| f.get(0))?)
}

impl Row {
    fn stopped(&self, spent: i64, month: &str) -> bool {
        spent >= self.monthly_limit && self.unlocked_month.as_deref() != Some(month)
    }

    fn active(&self, e: &AppState) -> ApiResult<Option<Active>> {
        let open = |purpose, sealed: &Option<String>| match sealed {
            Some(sealed) => e.secrets.open(purpose, sealed),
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

fn within_budget(c: &Connection, e: &AppState) -> ApiResult<Row> {
    let row = row(c)?.ok_or(ApiError::Invalid(ErrorCode::AssistantOff))?;
    let month = month_of(e.clock.today());
    if row.stopped(spent(c, &month)?, &month) {
        return Err(ApiError::Conflict(ErrorCode::AssistantLimit));
    }
    Ok(row)
}

pub(super) async fn check_budget(e: &AppState) -> ApiResult<()> {
    let state = e.clone();
    e.db.read(move |c| within_budget(c, &state).map(|_| ())).await
}

/// What is needed to ask the model now, or why it cannot be asked.
pub fn ready(c: &Connection, e: &AppState) -> ApiResult<Active> {
    let active =
        within_budget(c, e)?.active(e)?.ok_or(ApiError::Invalid(ErrorCode::AssistantOff))?;
    // The administrator may have removed it from the list since it was saved.
    check_url(&e.config.providers, &active.endpoint.url)?;
    if let Some((voice, _)) = &active.voice {
        check_url(&e.config.providers, &voice.url)?;
    }
    Ok(active)
}

pub fn keep_days(c: &Connection) -> ApiResult<Option<u32>> {
    Ok(row(c)?.and_then(|r| r.keep_days))
}

fn status(c: &Connection, e: &AppState) -> ApiResult<AssistantStatus> {
    let month = month_of(e.clock.today());
    let spent = spent(c, &month)?;
    let allowed = ALLOWED.iter().map(|a| (*a).to_owned()).chain(e.config.providers.clone());
    let row = row(c)?;
    let active = row.as_ref().map(|r| r.active(e)).transpose()?.flatten();
    let state = |purpose, sealed: &Option<String>| -> ApiResult<KeyState> {
        Ok(match sealed {
            None => KeyState::Missing,
            Some(s) if e.secrets.open(purpose, s)?.is_some() => KeyState::Saved,
            Some(_) => KeyState::Unreadable,
        })
    };
    let settings = row
        .as_ref()
        .map(|r| -> ApiResult<_> {
            let voice = match (&r.voice_url, &r.voice_model) {
                (Some(url), Some(model)) => Some(VoiceSettings {
                    url: url.clone(),
                    model: model.clone(),
                    key: state(VOICE_KEY, &r.voice_key)?,
                    price: r.voice_price,
                }),
                _ => None,
            };
            Ok(AssistantSettings {
                provider: r.provider,
                url: r.url.clone(),
                model: r.model.clone(),
                key: state(MODEL_KEY, &r.key)?,
                reads_images: r.reads_images,
                price: r.price,
                voice,
                monthly_limit: r.monthly_limit,
                unlocked: r.unlocked_month.as_deref() == Some(&month),
                keep_days: r.keep_days,
            })
        })
        .transpose()?;
    Ok(AssistantStatus {
        ready: active.is_some(),
        listens: active.is_some_and(|a| a.voice.is_some()),
        stopped: row.is_some_and(|r| r.stopped(spent, &month)),
        settings,
        spent,
        models: &MODELS,
        allowed: allowed.collect(),
    })
}

/// The scheme, host and port of an address without a user in it.
fn origin(url: &str) -> Option<String> {
    let (scheme, rest) = url.split_once("://")?;
    let host = rest.split(['/', '?', '#', '\\']).next()?;
    let clean = |b: u8| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'-' | b':');
    (!host.is_empty() && host.bytes().all(clean))
        .then(|| format!("{}://{}", scheme.to_lowercase(), host.to_lowercase()))
}

/// Only to the providers of the list: an address written by a user cannot reach the local network.
fn check_url(extra: &[String], url: &str) -> ApiResult<String> {
    let url = url.trim().trim_end_matches('/');
    let allowed = origin(url).is_some_and(|o| {
        ALLOWED.contains(&o.as_str()) || extra.iter().any(|p| origin(p).as_ref() == Some(&o))
    });
    let plain = !url.contains(['?', '#', '\\', '@']) && !url.contains("..");
    if allowed && plain && url.len() <= 200 {
        Ok(url.to_owned())
    } else {
        Err(ApiError::Invalid(ErrorCode::ProviderNotAllowed))
    }
}

fn check_model(model: &str) -> ApiResult<String> {
    let model = model.trim();
    let clean = |b: u8| b.is_ascii_alphanumeric() || b"-_.:/@".contains(&b);
    if model.is_empty() || model.len() > 100 || !model.bytes().all(clean) {
        return Err(ApiError::Invalid(ErrorCode::InvalidData));
    }
    Ok(model.to_owned())
}

pub async fn show(e: AppState) -> ApiResult<Json<AssistantStatus>> {
    e.db.clone().read(move |c| Ok(Json(status(c, &e)?))).await
}

pub async fn save(
    e: AppState,
    JsonBody(d): JsonBody<AssistantInput>,
) -> ApiResult<Json<AssistantStatus>> {
    if !d.accepted {
        return Err(ApiError::Invalid(ErrorCode::AssistantNotAccepted));
    }
    let amounts = [d.price.input, d.price.cached, d.price.output, d.monthly_limit];
    let voice_price = d.voice.as_ref().map_or(0, |v| v.price);
    if amounts.iter().chain([&voice_price]).any(|a| !(0..=1_000_000_000_000).contains(a))
        || d.keep_days.is_some_and(|n| !(1..=3650).contains(&n))
    {
        return Err(ApiError::Invalid(ErrorCode::InvalidData));
    }
    let (url, model) = (check_url(&e.config.providers, &d.url)?, check_model(&d.model)?);
    let voice = d
        .voice
        .map(|v| -> ApiResult<_> {
            Ok((check_url(&e.config.providers, &v.url)?, check_model(&v.model)?, v.key))
        })
        .transpose()?;
    let now = e.clock.seconds();
    e.db.clone()
        .write(move |c| {
            let prior = row(c)?;
            // A key belongs to where it was written for: another address does not receive it.
            let same = |a: &str, b: &str| origin(a) == origin(b);
            let kept =
                prior.as_ref().filter(|r| same(&r.url, &url)).and_then(|r| r.key.clone());
            let key = seal(&e, MODEL_KEY, d.key, kept)?;
            let (voice_url, voice_model, voice_key) = match voice {
                Some((url, model, key)) => {
                    let kept = prior
                        .as_ref()
                        .filter(|r| r.voice_url.as_deref().is_some_and(|v| same(v, &url)))
                        .and_then(|r| r.voice_key.clone());
                    (Some(url), Some(model), seal(&e, VOICE_KEY, key, kept)?)
                }
                None => (None, None, None),
            };
            // The key of the model is not lent to another service.
            if let Some(v) = &voice_url
                && voice_key.is_none()
                && !same(v, &url)
            {
                return Err(ApiError::Invalid(ErrorCode::VoiceKeyMissing));
            }
            c.execute(
                "INSERT INTO assistant (id, provider, url, model, key, reads_images, input_price, cached_price,
                   output_price, voice_url, voice_model, voice_key, voice_price, monthly_limit, keep_days, accepted_at)
                 VALUES (1, ?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15)
                 ON CONFLICT DO UPDATE SET provider = excluded.provider, url = excluded.url, model = excluded.model,
                   key = excluded.key, reads_images = excluded.reads_images, input_price = excluded.input_price,
                   cached_price = excluded.cached_price, output_price = excluded.output_price,
                   voice_url = excluded.voice_url, voice_model = excluded.voice_model, voice_key = excluded.voice_key,
                   voice_price = excluded.voice_price, monthly_limit = excluded.monthly_limit,
                   keep_days = excluded.keep_days",
                params![
                    d.provider.code(),
                    url,
                    model,
                    key,
                    d.reads_images,
                    d.price.input,
                    d.price.cached,
                    d.price.output,
                    voice_url,
                    voice_model,
                    voice_key,
                    voice_price,
                    d.monthly_limit,
                    d.keep_days,
                    now
                ],
            )?;
            Ok(Json(status(c, &e)?))
        })
        .await
}

fn seal(
    e: &AppState,
    purpose: &str,
    new: Option<String>,
    kept: Option<String>,
) -> ApiResult<Option<String>> {
    match new.as_deref().map(str::trim) {
        None => Ok(kept),
        Some("") => Ok(None),
        // It travels in a header.
        Some(k) if k.len() <= 500 && k.bytes().all(|b| b.is_ascii_graphic()) => {
            e.secrets.seal(purpose, k).map(Some)
        }
        Some(_) => Err(ApiError::Invalid(ErrorCode::InvalidData)),
    }
}

/// Goes past the limit until the month ends.
pub fn go_past_limit(c: &Connection, e: &AppState) -> ApiResult<()> {
    let month = month_of(e.clock.today());
    c.execute("UPDATE assistant SET unlocked_month = ?1 WHERE id = 1", [month])?;
    Ok(())
}

pub async fn unlock(e: AppState) -> ApiResult<Json<AssistantStatus>> {
    e.db.clone()
        .write(move |c| {
            go_past_limit(c, &e)?;
            Ok(Json(status(c, &e)?))
        })
        .await
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_goes_out_to_the_providers_of_the_list() {
        let extra = ["http://127.0.0.1:9000".to_owned()];
        let ok = |u: &str| check_url(&extra, u);
        assert_eq!(ok(" https://api.openai.com/v1/ ").unwrap(), "https://api.openai.com/v1");
        assert!(ok("HTTPS://API.OPENAI.COM/v1").is_ok());
        assert!(ok("http://127.0.0.1:9000/v1").is_ok());
        for bad in [
            "http://api.openai.com/v1",
            "https://api.openai.com.example.com/v1",
            "https://api.openai.com@192.168.1.1/v1",
            "https://api.openai.com\\@192.168.1.1/v1",
            "https://192.168.1.1/v1",
            "http://127.0.0.1:9001/v1",
            "http://localhost/v1",
            "https://api.openai.com/v1?x=http://a",
            "https://api.openai.com/../x",
            "file:///data/keel.db",
            "",
        ] {
            assert!(ok(bad).is_err(), "{bad}");
        }
    }
}
