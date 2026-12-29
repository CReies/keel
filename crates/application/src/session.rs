//! Who gets in and what each session may do.

use crate::error::{AppError, AppResult, ErrorCode};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::sync::{Mutex, PoisonError};
use ts_rs::TS;

pub const DAY: i64 = 24 * 3600;
pub const DURATION: i64 = 30 * DAY;
/// Of the app, from the last day it was used.
pub const DEVICE_DURATION: i64 = 90 * DAY;
/// How much of a fingerprint names a session.
pub const SESSION_ID: i64 = 16;
const FREE_ATTEMPTS: u32 = 5;
const MIN_LENGTH: usize = 10;

/// Attempt control, for each user: the failures of one do not stop the others. Its keys are only
/// existing users, twice at most, and two fixed ones, so it does not grow with what is tried.
#[derive(Default)]
pub struct LoginGuard(Mutex<HashMap<String, Attempts>>);

/// For the names that nobody has.
pub const UNKNOWN: &str = "unknown";
/// Someone who already got in from this browser: whoever fails on purpose from another one does not
/// keep them out.
pub fn known(who: &str) -> String {
    format!("known:{who}")
}

/// For the codes that create a password.
pub const CODES: &str = "codes";

#[derive(Default)]
struct Attempts {
    failures: u32,
    blocked_until: i64,
}

impl LoginGuard {
    /// Counts the attempt before checking it: several requests at once do not evade the limit.
    /// From the fifth failure it waits one minute, doubling the wait up to 16 minutes.
    pub fn attempt(&self, who: &str, now: i64) -> AppResult<()> {
        let mut all = self.0.lock().unwrap_or_else(PoisonError::into_inner);
        let i = all.entry(who.to_owned()).or_default();
        let remaining = i.blocked_until - now;
        if remaining > 0 {
            return Err(AppError::TooManyAttempts(remaining));
        }
        i.failures += 1;
        if i.failures >= FREE_ATTEMPTS {
            i.blocked_until = now + (60_i64 << (i.failures - FREE_ATTEMPTS).min(4));
        }
        Ok(())
    }

    pub fn succeed(&self, who: &str) {
        self.0.lock().unwrap_or_else(PoisonError::into_inner).remove(who);
    }
}

/// Who is using Keel.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "session/")]
pub struct Person {
    pub id: String,
    pub name: String,
    /// Invites the others. It also was the only user, before there could be more.
    pub admin: bool,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "session/")]
pub struct SessionStatus {
    /// Whether the first user already has a password.
    pub configured: bool,
    pub active: bool,
    pub user: Option<Person>,
    /// Of the server, for the app to know whether they match.
    pub version: &'static str,
}

impl SessionStatus {
    pub const fn new(configured: bool, user: Option<Person>) -> Self {
        Self { configured, active: user.is_some(), user, version: env!("CARGO_PKG_VERSION") }
    }
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "session/")]
pub struct LoginInput {
    /// Empty: the first user. It is how the versions with a single one ask for it.
    #[serde(default)]
    #[ts(optional)]
    pub name: Option<String>,
    pub password: String,
    /// The name of the phone, only from the app. Its session is renewed while it is used.
    #[serde(default)]
    #[ts(optional)]
    pub device: Option<String>,
}

/// A phone or a browser that is logged in.
#[derive(Serialize, TS)]
#[ts(export, export_to = "session/")]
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
#[ts(export, export_to = "session/")]
pub struct SetupInput {
    pub code: String,
    pub password: String,
    /// The name of the phone, only from the app.
    #[serde(default)]
    #[ts(optional)]
    pub device: Option<String>,
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "session/")]
pub struct PasswordInput {
    pub current: String,
    pub password: String,
}

pub fn check_password(password: &str) -> AppResult<()> {
    if password.chars().count() < MIN_LENGTH {
        return Err(AppError::Invalid(ErrorCode::PasswordTooShort { min: MIN_LENGTH }));
    }
    Ok(())
}

pub fn device_name(name: Option<String>) -> Option<String> {
    name.map(|n| n.trim().chars().take(60).collect::<String>()).filter(|n| !n.is_empty())
}

/// `Chrome, Android`. Only to tell the sessions apart in the settings.
pub fn browser_of(agent: &str) -> String {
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

impl Person {
    pub fn require_admin(&self) -> AppResult<()> {
        if self.admin { Ok(()) } else { Err(AppError::Forbidden(ErrorCode::AdminOnly)) }
    }

    /// Browser tabs from the single-user version may still send writes without a user.
    pub fn check_user(&self, expected: Option<&[u8]>, browser: bool, safe: bool) -> AppResult<()> {
        let other = match expected {
            Some(id) => id != self.id.as_bytes(),
            None => browser && !self.admin && !safe,
        };
        if other { Err(AppError::Conflict(ErrorCode::OtherUser)) } else { Ok(()) }
    }
}

pub fn check_login(matches: bool, active: bool) -> AppResult<()> {
    if !matches {
        return Err(AppError::Invalid(ErrorCode::WrongPassword));
    }
    if !active {
        return Err(AppError::Forbidden(ErrorCode::UserInactive));
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn blocks_after_five_failures_and_doubles_the_wait() {
        let a = LoginGuard::default();
        (0..5).for_each(|_| a.attempt("one", 100).unwrap());
        assert!(matches!(a.attempt("one", 100), Err(AppError::TooManyAttempts(60))));
        a.attempt("one", 160).unwrap();
        assert!(matches!(a.attempt("one", 160), Err(AppError::TooManyAttempts(120))));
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
        assert!(matches!(a.attempt("one", t - 959), Err(AppError::TooManyAttempts(959))));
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
