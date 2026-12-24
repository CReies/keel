//! A single user, a hashed password and sessions in the database.

use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use argon2::{
    Argon2,
    password_hash::{PasswordHasher, PasswordVerifier, phc::PasswordHash},
};
use axum::{
    Json,
    extract::{Path, Request, State},
    http::{HeaderMap, HeaderValue, header},
    middleware::Next,
    response::{IntoResponse, Response},
};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::sync::{Mutex, PoisonError};
use ts_rs::TS;

const COOKIE: &str = "keel_session";
const DAY: i64 = 24 * 3600;
const DURATION: i64 = 30 * DAY;
/// Of the app, from the last day it was used.
const DEVICE_DURATION: i64 = 90 * DAY;
/// How much of a fingerprint names a device.
const DEVICE_ID: i64 = 16;
const FREE_ATTEMPTS: u32 = 5;
const MIN_LENGTH: usize = 10;

/// Attempt control. It is global because there is only one user.
#[derive(Default)]
pub struct LoginGuard(Mutex<Attempts>);

#[derive(Default)]
struct Attempts {
    failures: u32,
    blocked_until: i64,
}

impl LoginGuard {
    /// Counts the attempt before checking it: several requests at once do not evade the limit.
    /// From the fifth failure it waits one minute, doubling the wait up to 16 minutes.
    fn attempt(&self, now: i64) -> ApiResult<()> {
        let mut i = self.0.lock().unwrap_or_else(PoisonError::into_inner);
        let remaining = i.blocked_until - now;
        if remaining > 0 {
            return Err(ApiError::TooManyAttempts(remaining));
        }
        i.failures += 1;
        if i.failures >= FREE_ATTEMPTS {
            i.blocked_until = now + (60_i64 << (i.failures - FREE_ATTEMPTS).min(4));
        }
        Ok(())
    }

    fn succeed(&self) {
        *self.0.lock().unwrap_or_else(PoisonError::into_inner) = Attempts::default();
    }
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct SessionStatus {
    pub configured: bool,
    pub active: bool,
    /// Of the server, for the app to know whether they match.
    pub version: &'static str,
}

impl SessionStatus {
    const fn new(configured: bool, active: bool) -> Self {
        Self { configured, active, version: env!("CARGO_PKG_VERSION") }
    }
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct LoginInput {
    password: String,
    /// The name of the phone, only from the app. Its session is renewed while it is used.
    #[serde(default)]
    #[ts(optional)]
    device: Option<String>,
}

/// A phone that is logged in.
#[derive(Serialize, TS)]
#[ts(export)]
pub struct Device {
    pub id: String,
    pub name: String,
    pub created_at: i64,
    /// To the day.
    pub seen_at: i64,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct SetupInput {
    code: String,
    password: String,
}

pub async fn show(State(e): State<AppState>, h: HeaderMap) -> ApiResult<Json<SessionStatus>> {
    let now = e.clock.seconds();
    let token = token_of(&h);
    e.db.read(move |c| {
        let active = match token {
            Some(f) => find(c, &f, now)?.is_some(),
            None => false,
        };
        Ok(Json(SessionStatus::new(value(c, "password")?.is_some(), active)))
    })
    .await
}

/// First use: requires the code the server wrote to its logs.
pub async fn setup(State(e): State<AppState>, Json(d): Json<SetupInput>) -> ApiResult<Response> {
    let now = e.clock.seconds();
    if d.password.chars().count() < MIN_LENGTH {
        return Err(ApiError::Invalid(ErrorCode::PasswordTooShort { min: MIN_LENGTH }));
    }
    e.login_guard.attempt(now)?;
    let (expected, already) =
        e.db.read(|c| Ok((value(c, "initial_code")?, value(c, "password")?.is_some()))).await?;
    if already {
        return Err(ApiError::Conflict(ErrorCode::PasswordAlreadySet));
    }
    if expected != Some(fingerprint(&d.code.trim().to_lowercase())) {
        return Err(ApiError::Invalid(ErrorCode::WrongSetupCode));
    }
    let hash = hash_password(d.password).await?;
    e.db.write(move |c| {
        let n = c.execute(
            "INSERT INTO settings VALUES ('password', ?1) ON CONFLICT DO NOTHING",
            [hash],
        )?;
        if n == 0 {
            return Err(ApiError::Conflict(ErrorCode::PasswordAlreadySet));
        }
        c.execute("DELETE FROM settings WHERE key = 'initial_code'", [])?;
        Ok(())
    })
    .await?;
    e.login_guard.succeed();
    open(&e, now, None).await
}

pub async fn login(State(e): State<AppState>, Json(d): Json<LoginInput>) -> ApiResult<Response> {
    let now = e.clock.seconds();
    e.login_guard.attempt(now)?;
    let saved =
        e.db.read(|c| value(c, "password"))
            .await?
            .ok_or(ApiError::Conflict(ErrorCode::PasswordNotSet))?;
    let correct = tokio::task::spawn_blocking(move || {
        PasswordHash::new(&saved)
            .map(|h| Argon2::default().verify_password(d.password.as_bytes(), &h).is_ok())
    })
    .await
    .map_err(|x| ApiError::Internal(x.to_string()))?
    .map_err(|x| ApiError::Internal(x.to_string()))?;
    if !correct {
        return Err(ApiError::Invalid(ErrorCode::WrongPassword));
    }
    e.login_guard.succeed();
    let device = d.device.map(|n| n.trim().chars().take(60).collect::<String>());
    open(&e, now, device.filter(|n| !n.is_empty())).await
}

pub async fn logout(State(e): State<AppState>, h: HeaderMap) -> ApiResult<Response> {
    if let Some(f) = token_of(&h) {
        e.db.write(move |c| {
            c.execute("DELETE FROM sessions WHERE fingerprint = ?1", [fingerprint(&f)])?;
            Ok(())
        })
        .await?;
    }
    with_cookie(&e, "", 0)
}

/// Protects the API: without a valid session no data is reachable.
pub async fn require(State(e): State<AppState>, req: Request, next: Next) -> Response {
    let now = e.clock.seconds();
    let Some(token) = token_of(req.headers()) else {
        return ApiError::NoSession.into_response();
    };
    let key = token.clone();
    match e.db.read(move |c| Ok(find(c, &key, now)?)).await {
        Ok(Some(session)) => {
            if session.renews
                && let Err(x) = renew(&e, token, now).await
            {
                // It is still valid: tomorrow or in the next request it is tried again.
                tracing::warn!(%x, "the session of a device could not be renewed");
            }
            next.run(req).await
        }
        Ok(None) => ApiError::NoSession.into_response(),
        Err(x) => x.into_response(),
    }
}

async fn renew(e: &AppState, token: String, now: i64) -> ApiResult<()> {
    e.db.write(move |c| {
        c.execute(
            "UPDATE sessions SET seen_at = ?2, expires_at = ?3 WHERE fingerprint = ?1",
            params![fingerprint(&token), now, now + DEVICE_DURATION],
        )?;
        Ok(())
    })
    .await
}

/// The phones that can still get in.
pub async fn devices(State(e): State<AppState>) -> ApiResult<Json<Vec<Device>>> {
    let now = e.clock.seconds();
    e.db.read(move |c| Ok(Json(list_devices(c, now)?))).await
}

/// Closes the session of a phone, for example a lost one.
pub async fn revoke(
    State(e): State<AppState>,
    Path(id): Path<String>,
) -> ApiResult<Json<Vec<Device>>> {
    let now = e.clock.seconds();
    e.db.write(move |c| {
        c.execute(
            "DELETE FROM sessions WHERE device IS NOT NULL AND substr(fingerprint, 1, ?2) = ?1",
            params![id, DEVICE_ID],
        )?;
        Ok(Json(list_devices(c, now)?))
    })
    .await
}

fn list_devices(c: &Connection, now: i64) -> rusqlite::Result<Vec<Device>> {
    c.prepare_cached(
        "SELECT substr(s.fingerprint, 1, ?2), s.device, s.created_at, s.seen_at
         FROM sessions s JOIN settings g ON g.key = 'generation' AND g.value = s.generation
         WHERE s.device IS NOT NULL AND s.expires_at > ?1
         ORDER BY s.seen_at DESC, s.created_at DESC",
    )?
    .query_map(params![now, DEVICE_ID], |f| {
        Ok(Device { id: f.get(0)?, name: f.get(1)?, created_at: f.get(2)?, seen_at: f.get(3)? })
    })?
    .collect()
}

/// Rejects writes a browser sends from another site.
pub async fn same_origin(req: Request, next: Next) -> Response {
    if !req.method().is_safe() {
        let text = |n| req.headers().get(n).and_then(|v| v.to_str().ok());
        let own = match (text(header::ORIGIN), text(header::HOST)) {
            (None, _) => true,
            (Some(o), Some(h)) => {
                o.split_once("://").is_some_and(|(_, a)| a.eq_ignore_ascii_case(h))
            }
            (Some(_), None) => false,
        };
        if !own {
            return ApiError::Forbidden(ErrorCode::OtherSite).into_response();
        }
    }
    next.run(req).await
}

/// If there is no password yet, generates the first-use code and returns it to be shown.
pub fn prepare_first_use(c: &Connection) -> ApiResult<Option<String>> {
    if value(c, "password")?.is_some() {
        return Ok(None);
    }
    let code = random::<5>()?;
    c.execute("INSERT OR REPLACE INTO settings VALUES ('initial_code', ?1)", [fingerprint(&code)])?;
    Ok(Some(code))
}

/// Forgets the password and invalidates earlier sessions. Financial data does not change.
pub fn reset(c: &Connection) -> ApiResult<()> {
    c.execute("DELETE FROM settings WHERE key = 'password'", [])?;
    c.execute(
        "UPDATE settings SET value = CAST(value AS INTEGER) + 1 WHERE key = 'generation'",
        [],
    )?;
    Ok(())
}

async fn open(e: &AppState, now: i64, device: Option<String>) -> ApiResult<Response> {
    let token = random::<32>()?;
    let h = fingerprint(&token);
    let duration = if device.is_some() { DEVICE_DURATION } else { DURATION };
    e.db.write(move |c| {
        c.execute("DELETE FROM sessions WHERE expires_at <= ?1", [now])?;
        c.execute(
            "INSERT INTO sessions (fingerprint, generation, created_at, expires_at, device, seen_at)
             SELECT ?1, value, ?2, ?3, ?4, ?2 FROM settings WHERE key = 'generation'",
            params![h, now, now + duration, device],
        )?;
        Ok(())
    })
    .await?;
    with_cookie(e, &token, duration)
}

fn with_cookie(e: &AppState, token: &str, max_age: i64) -> ApiResult<Response> {
    let secure = if e.config.https { "; Secure" } else { "" };
    let cookie =
        format!("{COOKIE}={token}; Path=/; HttpOnly; SameSite=Strict; Max-Age={max_age}{secure}");
    let cookie = HeaderValue::from_str(&cookie).map_err(|x| ApiError::Internal(x.to_string()))?;
    let body = Json(SessionStatus::new(true, max_age > 0));
    Ok(([(header::SET_COOKIE, cookie)], body).into_response())
}

fn token_of(h: &HeaderMap) -> Option<String> {
    h.get_all(header::COOKIE)
        .iter()
        .filter_map(|v| v.to_str().ok())
        .flat_map(|v| v.split(';'))
        .filter_map(|p| p.trim().split_once('='))
        .find(|(n, v)| *n == COOKIE && !v.is_empty())
        .map(|(_, v)| v.to_owned())
}

struct Session {
    /// It is the app and it has not been seen today.
    renews: bool,
}

fn find(c: &Connection, token: &str, now: i64) -> rusqlite::Result<Option<Session>> {
    c.prepare_cached(
        "SELECT s.device IS NOT NULL AND s.seen_at <= ?2 - ?3
         FROM sessions s JOIN settings g ON g.key = 'generation' AND g.value = s.generation
         WHERE s.fingerprint = ?1 AND s.expires_at > ?2",
    )?
    .query_row(params![fingerprint(token), now, DAY], |f| Ok(Session { renews: f.get(0)? }))
    .optional()
}

fn value(c: &Connection, key: &str) -> ApiResult<Option<String>> {
    Ok(c.query_row("SELECT value FROM settings WHERE key = ?1", [key], |f| f.get(0)).optional()?)
}

async fn hash_password(password: String) -> ApiResult<String> {
    tokio::task::spawn_blocking(move || {
        Argon2::default().hash_password(password.as_bytes()).map(|h| h.to_string())
    })
    .await
    .map_err(|x| ApiError::Internal(x.to_string()))?
    .map_err(|x| ApiError::Internal(x.to_string()))
}

fn random<const N: usize>() -> ApiResult<String> {
    let mut b = [0_u8; N];
    getrandom::fill(&mut b).map_err(|x| ApiError::Internal(x.to_string()))?;
    Ok(hex::encode(b))
}

pub(crate) fn fingerprint(text: &str) -> String {
    hex::encode(Sha256::digest(text.as_bytes()))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn blocks_after_five_failures_and_doubles_the_wait() {
        let a = LoginGuard::default();
        (0..5).for_each(|_| a.attempt(100).unwrap());
        assert!(matches!(a.attempt(100), Err(ApiError::TooManyAttempts(60))));
        a.attempt(160).unwrap();
        assert!(matches!(a.attempt(160), Err(ApiError::TooManyAttempts(120))));
        a.succeed();
        assert!(a.attempt(160).is_ok());
    }

    #[test]
    fn the_wait_has_a_ceiling() {
        let a = LoginGuard::default();
        let mut t = 0;
        for _ in 0..50 {
            a.attempt(t).unwrap();
            t += 960;
        }
        assert!(matches!(a.attempt(t - 959), Err(ApiError::TooManyAttempts(959))));
    }
}
