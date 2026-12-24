//! Who gets in: a hashed password for each user and their sessions.

use crate::Hub;
use crate::error::{ApiError, ApiResult, ErrorCode};
use argon2::{
    Argon2,
    password_hash::{PasswordHasher, PasswordVerifier, phc::PasswordHash},
};
use axum::{
    Json,
    extract::{FromRequestParts, Path, Request, State},
    http::{HeaderMap, HeaderValue, header, request::Parts},
    middleware::Next,
    response::{IntoResponse, Response},
};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::sync::{Mutex, PoisonError};
use ts_rs::TS;

const COOKIE: &str = "keel_session";
/// The user whose data the device is showing. If the session is of someone else, nothing is done.
pub const USER_HEADER: &str = "x-keel-user";
const DAY: i64 = 24 * 3600;
const DURATION: i64 = 30 * DAY;
/// Of the app, from the last day it was used.
const DEVICE_DURATION: i64 = 90 * DAY;
/// How much of a fingerprint names a session.
const SESSION_ID: i64 = 16;
const FREE_ATTEMPTS: u32 = 5;
const MIN_LENGTH: usize = 10;

/// Attempt control, for each user: the failures of one do not stop the others. Its keys are only
/// existing users and two fixed ones, so it does not grow with what is tried.
#[derive(Default)]
pub struct LoginGuard(Mutex<HashMap<String, Attempts>>);

/// For the names that nobody has.
const UNKNOWN: &str = "unknown";
/// For the codes that create a password.
const CODES: &str = "codes";

#[derive(Default)]
struct Attempts {
    failures: u32,
    blocked_until: i64,
}

impl LoginGuard {
    /// Counts the attempt before checking it: several requests at once do not evade the limit.
    /// From the fifth failure it waits one minute, doubling the wait up to 16 minutes.
    fn attempt(&self, who: &str, now: i64) -> ApiResult<()> {
        let mut all = self.0.lock().unwrap_or_else(PoisonError::into_inner);
        let i = all.entry(who.to_owned()).or_default();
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

    fn succeed(&self, who: &str) {
        self.0.lock().unwrap_or_else(PoisonError::into_inner).remove(who);
    }
}

/// Who is using Keel.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export)]
pub struct Person {
    pub id: String,
    pub name: String,
    /// Invites the others. It also was the only user, before there could be more.
    pub admin: bool,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct SessionStatus {
    /// Whether the first user already has a password.
    pub configured: bool,
    pub active: bool,
    pub user: Option<Person>,
    /// Of the server, for the app to know whether they match.
    pub version: &'static str,
}

impl SessionStatus {
    const fn new(configured: bool, user: Option<Person>) -> Self {
        Self { configured, active: user.is_some(), user, version: env!("CARGO_PKG_VERSION") }
    }
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct LoginInput {
    /// Empty: the first user. It is how the versions with a single one ask for it.
    #[serde(default)]
    #[ts(optional)]
    name: Option<String>,
    password: String,
    /// The name of the phone, only from the app. Its session is renewed while it is used.
    #[serde(default)]
    #[ts(optional)]
    device: Option<String>,
}

/// A phone or a browser that is logged in.
#[derive(Serialize, TS)]
#[ts(export)]
pub struct Device {
    pub id: String,
    pub name: String,
    pub created_at: i64,
    /// To the day.
    pub seen_at: i64,
    /// Whether it is a phone with the app.
    pub app: bool,
    /// The one that is asking.
    pub current: bool,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct SetupInput {
    code: String,
    password: String,
    /// The name of the phone, only from the app.
    #[serde(default)]
    #[ts(optional)]
    device: Option<String>,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct PasswordInput {
    current: String,
    password: String,
}

/// The session behind a request.
#[derive(Debug, Clone)]
pub struct Visitor {
    pub person: Person,
    fingerprint: String,
}

impl<S: Sync> FromRequestParts<S> for Visitor {
    type Rejection = ApiError;

    async fn from_request_parts(parts: &mut Parts, _: &S) -> Result<Self, Self::Rejection> {
        parts.extensions.get::<Self>().cloned().ok_or(ApiError::NoSession)
    }
}

/// The administrator. Anyone else is turned away before anything is done.
pub struct Admin(pub Person);

impl<S: Sync> FromRequestParts<S> for Admin {
    type Rejection = ApiError;

    async fn from_request_parts(parts: &mut Parts, s: &S) -> Result<Self, Self::Rejection> {
        let v = Visitor::from_request_parts(parts, s).await?;
        if v.person.admin {
            Ok(Self(v.person))
        } else {
            Err(ApiError::Forbidden(ErrorCode::AdminOnly))
        }
    }
}

pub async fn show(State(h): State<Hub>, headers: HeaderMap) -> ApiResult<Json<SessionStatus>> {
    let now = h.clock.seconds();
    let token = token_of(&headers);
    h.system
        .read(move |c| {
            let person = match token {
                Some(t) => find(c, &t, now)?.map(|s| s.visitor.person),
                None => None,
            };
            let configured = c
                .prepare_cached("SELECT 1 FROM users WHERE admin = 1 AND password IS NOT NULL")?
                .exists([])?;
            Ok(Json(SessionStatus::new(configured, person)))
        })
        .await
}

fn check_password(password: &str) -> ApiResult<()> {
    if password.chars().count() < MIN_LENGTH {
        return Err(ApiError::Invalid(ErrorCode::PasswordTooShort { min: MIN_LENGTH }));
    }
    Ok(())
}

/// Creates the password with the code of an invitation or, the first time, the one the server
/// wrote to its logs. Each code works once.
pub async fn setup(
    State(h): State<Hub>,
    headers: HeaderMap,
    Json(d): Json<SetupInput>,
) -> ApiResult<Response> {
    let now = h.clock.seconds();
    check_password(&d.password)?;
    h.login_guard.attempt(CODES, now)?;
    let code = fingerprint(&d.code.trim().to_lowercase());
    let known = code.clone();
    let valid = "code = ?1 AND active = 1 AND (code_expires_at IS NULL OR code_expires_at > ?2)";
    let sql = format!("SELECT 1 FROM users WHERE {valid}");
    if !h.system.read(move |c| Ok(c.prepare(&sql)?.exists(params![known, now])?)).await? {
        return Err(ApiError::Invalid(ErrorCode::WrongSetupCode));
    }
    let hash = hash_password(d.password).await?;
    let sql = format!(
        "UPDATE users SET password = ?3, code = NULL, code_expires_at = NULL WHERE {valid}
         RETURNING id, name, admin"
    );
    let person = h
        .system
        .write(move |c| Ok(c.query_row(&sql, params![code, now, hash], person_of).optional()?))
        .await?
        .ok_or(ApiError::Invalid(ErrorCode::WrongSetupCode))?;
    h.login_guard.succeed(CODES);
    h.login_guard.succeed(&person.id);
    open(&h, now, person, device_name(d.device), &headers).await
}

fn person_of(f: &rusqlite::Row) -> rusqlite::Result<Person> {
    Ok(Person { id: f.get(0)?, name: f.get(1)?, admin: f.get(2)? })
}

fn device_name(name: Option<String>) -> Option<String> {
    name.map(|n| n.trim().chars().take(60).collect::<String>()).filter(|n| !n.is_empty())
}

pub async fn login(
    State(h): State<Hub>,
    headers: HeaderMap,
    Json(d): Json<LoginInput>,
) -> ApiResult<Response> {
    let now = h.clock.seconds();
    let name = d.name.map(|n| n.trim().to_owned());
    let first = name.is_none();
    let found = h
        .system
        .read(move |c| {
            let mut s = c.prepare_cached(
                "SELECT id, name, admin, password, active FROM users
                 WHERE CASE WHEN ?1 IS NULL THEN admin = 1 ELSE name = ?1 END",
            )?;
            let row = |f: &rusqlite::Row| {
                Ok((person_of(f)?, f.get::<_, Option<String>>(3)?, f.get::<_, bool>(4)?))
            };
            Ok(s.query_row([name], row).optional()?)
        })
        .await?;
    let who = found.as_ref().map_or(UNKNOWN, |(p, ..)| p.id.as_str()).to_owned();
    h.login_guard.attempt(&who, now)?;
    let Some((person, Some(saved), active)) = found else {
        if first {
            return Err(ApiError::Conflict(ErrorCode::PasswordNotSet));
        }
        // It takes as long as a wrong password: it does not tell which names exist.
        hash_password(d.password).await?;
        return Err(ApiError::Invalid(ErrorCode::WrongPassword));
    };
    if !matches(d.password, saved).await? {
        return Err(ApiError::Invalid(ErrorCode::WrongPassword));
    }
    if !active {
        return Err(ApiError::Forbidden(ErrorCode::UserInactive));
    }
    h.login_guard.succeed(&who);
    open(&h, now, person, device_name(d.device), &headers).await
}

async fn matches(password: String, saved: String) -> ApiResult<bool> {
    tokio::task::spawn_blocking(move || {
        PasswordHash::new(&saved)
            .map(|h| Argon2::default().verify_password(password.as_bytes(), &h).is_ok())
    })
    .await
    .map_err(|x| ApiError::Internal(x.to_string()))?
    .map_err(|x| ApiError::Internal(x.to_string()))
}

/// Asks for the current one, and closes the other sessions.
pub async fn change_password(
    State(h): State<Hub>,
    v: Visitor,
    Json(d): Json<PasswordInput>,
) -> ApiResult<Json<Vec<Device>>> {
    let now = h.clock.seconds();
    check_password(&d.password)?;
    h.login_guard.attempt(&v.person.id, now)?;
    let id = v.person.id.clone();
    let saved: Option<String> = h
        .system
        .read(move |c| {
            Ok(c.query_row("SELECT password FROM users WHERE id = ?1", [id], |f| f.get(0))?)
        })
        .await?;
    if !matches(d.current, saved.ok_or(ApiError::NoSession)?).await? {
        return Err(ApiError::Invalid(ErrorCode::WrongPassword));
    }
    h.login_guard.succeed(&v.person.id);
    let hash = hash_password(d.password).await?;
    h.system
        .write(move |c| {
            c.execute("UPDATE users SET password = ?2 WHERE id = ?1", [&v.person.id, &hash])?;
            c.execute(
                "DELETE FROM sessions WHERE user_id = ?1 AND fingerprint <> ?2",
                [&v.person.id, &v.fingerprint],
            )?;
            Ok(Json(list_sessions(c, &v, now, false)?))
        })
        .await
}

pub async fn logout(State(h): State<Hub>, headers: HeaderMap) -> ApiResult<Response> {
    if let Some(f) = token_of(&headers) {
        h.system
            .write(move |c| {
                c.execute("DELETE FROM sessions WHERE fingerprint = ?1", [fingerprint(&f)])?;
                Ok(())
            })
            .await?;
    }
    with_cookie(&h, "", 0, None)
}

/// Protects the API: without a valid session no data is reachable, and with one, only what
/// belongs to its user.
pub async fn require(State(h): State<Hub>, mut req: Request, next: Next) -> Response {
    let now = h.clock.seconds();
    let Some(token) = token_of(req.headers()) else {
        return ApiError::NoSession.into_response();
    };
    let session = match h.system.read(move |c| Ok(find(c, &token, now)?)).await {
        Ok(Some(session)) => session,
        Ok(None) => return ApiError::NoSession.into_response(),
        Err(x) => return x.into_response(),
    };
    let visitor = session.visitor;
    // Another user got in on that device: what was on the screen, or waiting to be sent, is not theirs.
    let is_another = match req.headers().get(USER_HEADER) {
        Some(expected) => expected.as_bytes() != visitor.person.id.as_bytes(),
        // A tab still open from when there was a single user does not say it: what it has is of the first.
        None => session.browser && !visitor.person.admin && !req.method().is_safe(),
    };
    if is_another {
        return ApiError::Conflict(ErrorCode::OtherUser).into_response();
    }
    if session.renews
        && let Err(x) = renew(&h, visitor.fingerprint.clone(), now).await
    {
        // It is still valid: tomorrow or in the next request it is tried again.
        tracing::warn!(%x, "a session could not be renewed");
    }
    match h.person(&visitor.person.id).await {
        Ok(e) => {
            req.extensions_mut().insert(e);
            req.extensions_mut().insert(visitor);
            next.run(req).await
        }
        Err(x) => x.into_response(),
    }
}

/// Only the app lasts longer by being used.
async fn renew(h: &Hub, fingerprint: String, now: i64) -> ApiResult<()> {
    h.system
        .write(move |c| {
            c.execute(
                "UPDATE sessions SET seen_at = ?2,
                   expires_at = CASE WHEN device IS NULL THEN expires_at ELSE ?3 END
                 WHERE fingerprint = ?1",
                params![fingerprint, now, now + DEVICE_DURATION],
            )?;
            Ok(())
        })
        .await
}

/// The phones that can still get in.
pub async fn devices(State(h): State<Hub>, v: Visitor) -> ApiResult<Json<Vec<Device>>> {
    let now = h.clock.seconds();
    h.system.read(move |c| Ok(Json(list_sessions(c, &v, now, true)?))).await
}

/// The phones and the browsers.
pub async fn sessions(State(h): State<Hub>, v: Visitor) -> ApiResult<Json<Vec<Device>>> {
    let now = h.clock.seconds();
    h.system.read(move |c| Ok(Json(list_sessions(c, &v, now, false)?))).await
}

/// Closes the session of a phone, for example a lost one.
pub async fn revoke(
    State(h): State<Hub>,
    v: Visitor,
    Path(id): Path<String>,
) -> ApiResult<Json<Vec<Device>>> {
    close_one(&h, v, id, true).await
}

/// Closes any session of this user.
pub async fn close(
    State(h): State<Hub>,
    v: Visitor,
    Path(id): Path<String>,
) -> ApiResult<Json<Vec<Device>>> {
    close_one(&h, v, id, false).await
}

async fn close_one(h: &Hub, v: Visitor, id: String, app: bool) -> ApiResult<Json<Vec<Device>>> {
    let now = h.clock.seconds();
    h.system
        .write(move |c| {
            c.execute(
                "DELETE FROM sessions WHERE user_id = ?1 AND substr(fingerprint, 1, ?3) = ?2
                   AND (device IS NOT NULL OR NOT ?4)",
                params![v.person.id, id, SESSION_ID, app],
            )?;
            Ok(Json(list_sessions(c, &v, now, app)?))
        })
        .await
}

fn list_sessions(
    c: &Connection,
    v: &Visitor,
    now: i64,
    app: bool,
) -> rusqlite::Result<Vec<Device>> {
    c.prepare_cached(
        "SELECT substr(fingerprint, 1, ?3), coalesce(device, browser, ''), created_at, seen_at,
                device IS NOT NULL, fingerprint = ?4
         FROM sessions
         WHERE user_id = ?1 AND expires_at > ?2 AND (device IS NOT NULL OR NOT ?5)
         ORDER BY seen_at DESC, created_at DESC",
    )?
    .query_map(params![v.person.id, now, SESSION_ID, v.fingerprint, app], |f| {
        Ok(Device {
            id: f.get(0)?,
            name: f.get(1)?,
            created_at: f.get(2)?,
            seen_at: f.get(3)?,
            app: f.get(4)?,
            current: f.get(5)?,
        })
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

/// If the first user has no password yet, generates the code and returns it to be shown.
pub fn prepare_first_use(c: &Connection) -> ApiResult<Option<String>> {
    let code = random::<5>()?;
    let n = c.execute(
        "UPDATE users SET code = ?1, code_expires_at = NULL WHERE admin = 1 AND password IS NULL",
        [fingerprint(&code)],
    )?;
    Ok((n > 0).then_some(code))
}

/// Forgets the password of a user, closes its sessions and answers the code to create another.
/// Its finances do not change.
pub fn reset(c: &Connection, id: &str, expires_at: Option<i64>) -> ApiResult<String> {
    let code = random::<5>()?;
    let n = c.execute(
        "UPDATE users SET password = NULL, code = ?2, code_expires_at = ?3 WHERE id = ?1",
        params![id, fingerprint(&code), expires_at],
    )?;
    if n == 0 {
        return Err(ApiError::NotFound(ErrorCode::UserNotFound));
    }
    c.execute("DELETE FROM sessions WHERE user_id = ?1", [id])?;
    Ok(code)
}

async fn open(
    h: &Hub,
    now: i64,
    person: Person,
    device: Option<String>,
    headers: &HeaderMap,
) -> ApiResult<Response> {
    let token = random::<32>()?;
    let key = fingerprint(&token);
    let duration = if device.is_some() { DEVICE_DURATION } else { DURATION };
    let agent = headers.get(header::USER_AGENT).and_then(|v| v.to_str().ok()).unwrap_or_default();
    let browser = device.is_none().then(|| browser_of(agent));
    let id = person.id.clone();
    h.system
        .write(move |c| {
            c.execute("DELETE FROM sessions WHERE expires_at <= ?1", [now])?;
            // It may have been deactivated while the password was being checked.
            let n = c.execute(
                "INSERT INTO sessions (fingerprint, user_id, created_at, expires_at, seen_at, device, browser)
                 SELECT ?1, id, ?3, ?4, ?3, ?5, ?6 FROM users WHERE id = ?2 AND active = 1",
                params![key, id, now, now + duration, device, browser],
            )?;
            if n == 0 {
                return Err(ApiError::Forbidden(ErrorCode::UserInactive));
            }
            Ok(())
        })
        .await?;
    with_cookie(h, &token, duration, Some(person))
}

/// `Chrome, Android`. Only to tell the sessions apart in the settings.
fn browser_of(agent: &str) -> String {
    // The order matters: many also say that they are Chrome or Safari.
    let first = |names: &[(&'static str, &'static str)]| {
        names.iter().find(|(mark, _)| agent.contains(mark)).map(|(_, name)| *name)
    };
    let browser = first(&[
        ("Edg", "Edge"),
        ("OPR/", "Opera"),
        ("SamsungBrowser", "Samsung Internet"),
        ("Firefox", "Firefox"),
        ("Chrome", "Chrome"),
        ("Safari", "Safari"),
    ]);
    let system = first(&[
        ("Android", "Android"),
        ("iPhone", "iPhone"),
        ("iPad", "iPad"),
        ("Windows", "Windows"),
        ("Mac OS", "Mac"),
        ("Linux", "Linux"),
    ]);
    [browser, system].into_iter().flatten().collect::<Vec<_>>().join(", ")
}

fn with_cookie(h: &Hub, token: &str, max_age: i64, user: Option<Person>) -> ApiResult<Response> {
    let secure = if h.config.https { "; Secure" } else { "" };
    let cookie =
        format!("{COOKIE}={token}; Path=/; HttpOnly; SameSite=Strict; Max-Age={max_age}{secure}");
    let cookie = HeaderValue::from_str(&cookie).map_err(|x| ApiError::Internal(x.to_string()))?;
    let body = Json(SessionStatus::new(true, user));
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
    visitor: Visitor,
    /// It has not been seen today.
    renews: bool,
    /// It is not the app.
    browser: bool,
}

fn find(c: &Connection, token: &str, now: i64) -> rusqlite::Result<Option<Session>> {
    let fingerprint = fingerprint(token);
    c.prepare_cached(
        "SELECT u.id, u.name, u.admin, s.seen_at <= ?2 - ?3, s.device IS NULL
         FROM sessions s JOIN users u ON u.id = s.user_id AND u.active = 1
         WHERE s.fingerprint = ?1 AND s.expires_at > ?2",
    )?
    .query_row(params![fingerprint, now, DAY], |f| {
        let visitor = Visitor { person: person_of(f)?, fingerprint: fingerprint.clone() };
        Ok(Session { visitor, renews: f.get(3)?, browser: f.get(4)? })
    })
    .optional()
}

async fn hash_password(password: String) -> ApiResult<String> {
    tokio::task::spawn_blocking(move || {
        Argon2::default().hash_password(password.as_bytes()).map(|h| h.to_string())
    })
    .await
    .map_err(|x| ApiError::Internal(x.to_string()))?
    .map_err(|x| ApiError::Internal(x.to_string()))
}

pub(crate) fn random<const N: usize>() -> ApiResult<String> {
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
        (0..5).for_each(|_| a.attempt("one", 100).unwrap());
        assert!(matches!(a.attempt("one", 100), Err(ApiError::TooManyAttempts(60))));
        a.attempt("one", 160).unwrap();
        assert!(matches!(a.attempt("one", 160), Err(ApiError::TooManyAttempts(120))));
        // The other user was never stopped.
        a.attempt("two", 160).unwrap();
        a.succeed("one");
        assert!(a.attempt("one", 160).is_ok());
    }

    #[test]
    fn the_wait_has_a_ceiling() {
        let a = LoginGuard::default();
        let mut t = 0;
        for _ in 0..50 {
            a.attempt("one", t).unwrap();
            t += 960;
        }
        assert!(matches!(a.attempt("one", t - 959), Err(ApiError::TooManyAttempts(959))));
    }

    #[test]
    fn names_the_browser() {
        let chrome =
            "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/140.0 Mobile Safari/537.36";
        assert_eq!(browser_of(chrome), "Chrome, Android");
        assert_eq!(
            browser_of("Mozilla/5.0 (Windows NT 10.0) Chrome/140.0 Edg/140.0"),
            "Edge, Windows"
        );
        assert_eq!(browser_of("curl/8"), "");
    }
}
