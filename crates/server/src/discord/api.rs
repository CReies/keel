//! Requests to Discord.

use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::outgoing;
use serde_json::Value;
use std::sync::LazyLock;
use std::time::Duration;

static AGENT: LazyLock<ureq::Agent> =
    LazyLock::new(|| outgoing::private_agent(Duration::from_secs(30)));

/// Of a photo or a recording.
const MAX_FILE: u64 = 20 * 1024 * 1024;

/// No `Debug`: the token must not end up in a log.
#[derive(Clone)]
pub struct Api {
    base: String,
    token: String,
}

pub struct Application {
    pub id: String,
    pub name: String,
}

fn unavailable() -> ApiError {
    ApiError::Invalid(ErrorCode::DiscordUnavailable)
}

impl Api {
    pub fn new(base: String, token: String) -> Self {
        Self { base: base.trim_end_matches('/').to_owned(), token }
    }

    pub fn token(&self) -> &str {
        &self.token
    }

    /// Without a body it is a GET.
    pub async fn call(&self, path: String, body: Option<Value>) -> ApiResult<Value> {
        let api = self.clone();
        tokio::task::spawn_blocking(move || api.call_now(&path, body.as_ref()))
            .await
            .map_err(|e| ApiError::Internal(e.to_string()))?
    }

    fn call_now(&self, path: &str, body: Option<&Value>) -> ApiResult<Value> {
        let url = format!("{}{path}", self.base);
        let auth = format!("Bot {}", self.token);
        let mut tries = 0;
        loop {
            tries += 1;
            let sent = match body {
                Some(b) => AGENT.post(&url).header("authorization", &auth).send_json(b),
                None => AGENT.get(&url).header("authorization", &auth).call(),
            };
            // Its text could carry the address, which in a button includes a secret.
            let mut r = sent.map_err(|_| {
                tracing::warn!("Discord did not answer");
                unavailable()
            })?;
            let status = r.status().as_u16();
            let v: Value = r.body_mut().read_json().unwrap_or(Value::Null);
            match status {
                200..=299 => return Ok(v),
                401 => return Err(ApiError::Invalid(ErrorCode::DiscordTokenRejected)),
                429 if tries < 4 => {
                    let wait = v["retry_after"].as_f64().unwrap_or(1.0).clamp(0.1, 10.0);
                    std::thread::sleep(Duration::from_secs_f64(wait));
                }
                500.. if tries < 2 => std::thread::sleep(Duration::from_secs(1)),
                _ => {
                    // Its number says what was wrong without repeating what was sent.
                    let code = v["code"].as_i64();
                    tracing::warn!(status, code, "Discord rejected a request");
                    return Err(unavailable());
                }
            }
        }
    }

    pub async fn application(&self) -> ApiResult<Application> {
        let v = self.call("/applications/@me".into(), None).await?;
        let id = v["id"].as_str().filter(|id| id.bytes().all(|b| b.is_ascii_digit()));
        let name = v["bot"]["username"].as_str().or(v["name"].as_str()).unwrap_or("Bot");
        Ok(Application { id: id.ok_or_else(unavailable)?.to_owned(), name: name.to_owned() })
    }

    /// Where to listen. The token is sent there, so it has to be Discord's.
    pub async fn gateway(&self) -> ApiResult<String> {
        let v = self.call("/gateway/bot".into(), None).await?;
        v["url"].as_str().filter(|u| self.is_gateway(u)).map(str::to_owned).ok_or_else(unavailable)
    }

    pub fn is_gateway(&self, url: &str) -> bool {
        if self.base.starts_with("https://") {
            host(url, "wss://").is_some_and(|h| h.ends_with(".discord.gg"))
        } else {
            url.starts_with("ws://127.0.0.1:")
        }
    }

    /// The file of a message. `None` if it is too large or it is not in Discord.
    pub async fn download(&self, url: &str) -> ApiResult<Option<Vec<u8>>> {
        let known = if self.base.starts_with("https://") {
            matches!(host(url, "https://"), Some("cdn.discordapp.com" | "media.discordapp.net"))
        } else {
            url.starts_with(&self.base)
        };
        if !known {
            return Ok(None);
        }
        let url = url.to_owned();
        tokio::task::spawn_blocking(move || {
            let mut r = AGENT.get(&url).call().map_err(|_| unavailable())?;
            if !r.status().is_success() {
                return Err(unavailable());
            }
            Ok(r.body_mut().with_config().limit(MAX_FILE).read_to_vec().ok())
        })
        .await
        .map_err(|e| ApiError::Internal(e.to_string()))?
    }
}

/// The host of an address, if it is exactly one name without a user or a port.
fn host<'a>(url: &'a str, scheme: &str) -> Option<&'a str> {
    let rest = url.strip_prefix(scheme)?;
    let host = rest.split(['/', '?', '#']).next()?;
    let clean = |b: u8| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'-');
    (!host.is_empty() && host.bytes().all(clean)).then_some(host)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_token_only_goes_to_discord() {
        let api = Api::new("https://discord.com/api/v10".into(), "t".into());
        assert!(api.is_gateway("wss://gateway.discord.gg"));
        assert!(api.is_gateway("wss://gateway-us-east1-b.discord.gg/?v=10"));
        for bad in [
            "ws://gateway.discord.gg",
            "wss://discord.gg.example.com",
            "wss://gateway.discord.gg@example.com",
            "wss://example.com/.discord.gg",
            "ws://127.0.0.1:1",
            "wss://gateway.discord.gg:8080",
        ] {
            assert!(!api.is_gateway(bad), "{bad}");
        }
    }
}
