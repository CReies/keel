//! Requests to Telegram. Its addresses carry the token: they never go into a log.

use crate::chats::Identity;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::outgoing;
use keel_application::chats::MAX_FILE;
use serde_json::{Value, json};
use std::sync::LazyLock;
use std::time::Duration;

/// How long Telegram holds a question while nothing happens, in seconds.
const HOLD: u64 = 50;

static AGENT: LazyLock<ureq::Agent> =
    LazyLock::new(|| outgoing::private_agent(Duration::from_secs(30)));
static PATIENT: LazyLock<ureq::Agent> =
    LazyLock::new(|| outgoing::private_agent(Duration::from_secs(HOLD + 20)));

/// No `Debug`: the token must not end up in a log.
#[derive(Clone)]
pub struct Api {
    base: String,
    token: String,
}

fn unavailable() -> ApiError {
    ApiError::Invalid(ErrorCode::TelegramUnavailable)
}

/// In its own thread: Keel does not wait for it when it stops.
async fn apart<T: Send + 'static>(
    f: impl FnOnce() -> ApiResult<T> + Send + 'static,
) -> ApiResult<T> {
    let (done, answer) = tokio::sync::oneshot::channel();
    std::thread::Builder::new()
        .name("telegram".into())
        .spawn(move || drop(done.send(f())))
        .map_err(|e| ApiError::Internal(e.to_string()))?;
    answer.await.map_err(|e| ApiError::Internal(e.to_string()))?
}

impl Api {
    pub fn new(base: String, token: String) -> Self {
        Self { base: base.trim_end_matches('/').to_owned(), token }
    }

    /// What goes before the secret part of the token.
    pub fn id(&self) -> &str {
        self.token.split(':').next().unwrap_or_default()
    }

    pub async fn call(&self, method: &'static str, body: Value) -> ApiResult<Value> {
        let api = self.clone();
        apart(move || api.call_now(&AGENT, method, &body)).await
    }

    fn call_now(&self, agent: &ureq::Agent, method: &str, body: &Value) -> ApiResult<Value> {
        let url = format!("{}/bot{}/{method}", self.base, self.token);
        let mut tries = 0;
        loop {
            tries += 1;
            // Its error could carry the address.
            let mut r = agent.post(&url).send_json(body).map_err(|_| {
                tracing::warn!(method, "Telegram did not answer");
                unavailable()
            })?;
            let status = r.status().as_u16();
            let mut v: Value = r.body_mut().read_json().unwrap_or(Value::Null);
            match status {
                200..=299 if v["ok"] == true => return Ok(v["result"].take()),
                // One that was never a token is not found.
                401 | 404 => return Err(ApiError::Invalid(ErrorCode::TelegramTokenRejected)),
                429 if tries < 4 => {
                    let wait = v["parameters"]["retry_after"].as_u64().unwrap_or(1).clamp(1, 30);
                    std::thread::sleep(Duration::from_secs(wait));
                }
                500.. if tries < 2 => std::thread::sleep(Duration::from_secs(1)),
                409 => {
                    tracing::warn!("something else is reading the messages of the Telegram bot");
                    return Err(unavailable());
                }
                _ => {
                    tracing::warn!(status, method, "Telegram rejected a request");
                    return Err(unavailable());
                }
            }
        }
    }

    pub async fn me(&self) -> ApiResult<Identity> {
        let v = self.call("getMe", json!({})).await?;
        let name = v["username"]
            .as_str()
            .filter(|n| !n.is_empty() && n.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_'));
        let id = v["id"].as_i64().ok_or_else(unavailable)?;
        Ok(Identity { id: id.to_string(), name: name.ok_or_else(unavailable)?.to_owned() })
    }

    pub async fn stop_webhook(&self) -> ApiResult<()> {
        self.call("deleteWebhook", json!({})).await.map(drop)
    }

    /// What happened from `offset` on, and forgets what came before. It waits until something does,
    /// unless it is in a `hurry`.
    pub async fn updates(&self, offset: i64, hurry: bool) -> ApiResult<Vec<Value>> {
        let api = self.clone();
        let body = json!({ "offset": offset, "timeout": if hurry { 0 } else { HOLD },
            "allowed_updates": ["message", "callback_query"] });
        let v = apart(move || api.call_now(&PATIENT, "getUpdates", &body)).await?;
        match v {
            Value::Array(list) => Ok(list),
            _ => Err(unavailable()),
        }
    }

    /// `None` if it is too large.
    pub async fn download(&self, file_id: &str) -> ApiResult<Option<Vec<u8>>> {
        let v = self.call("getFile", json!({ "file_id": file_id })).await?;
        let clean = |b: u8| b.is_ascii_alphanumeric() || b"-_./".contains(&b);
        let path = v["file_path"].as_str().filter(|p| p.bytes().all(clean) && !p.contains(".."));
        let url = format!("{}/file/bot{}/{}", self.base, self.token, path.ok_or_else(unavailable)?);
        apart(move || {
            let mut r = AGENT.get(&url).call().map_err(|_| unavailable())?;
            if !r.status().is_success() {
                return Err(unavailable());
            }
            Ok(r.body_mut().with_config().limit(MAX_FILE).read_to_vec().ok())
        })
        .await
    }
}
