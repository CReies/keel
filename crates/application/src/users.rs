use crate::error::{AppError, AppResult, ErrorCode};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// How the first user is called until it chooses another name.
pub const FIRST_NAME: &str = "admin";

pub const CODE_LASTS: i64 = 7 * 24 * 3600;
const MAX_NAME: usize = 40;

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "session/")]
pub struct User {
    pub id: String,
    pub name: String,
    pub admin: bool,
    pub active: bool,
    /// It has not created its password yet.
    pub invited: bool,
}

/// The code is only shown now: what is kept cannot be turned back into it.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "session/")]
pub struct Invitation {
    pub user: User,
    pub code: String,
    pub expires_at: i64,
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "session/")]
pub struct UserInput {
    pub name: String,
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "session/")]
pub struct UserStatus {
    pub active: bool,
}

/// What is written to get in, so it cannot have anything that is not seen.
pub fn check_name(name: &str) -> AppResult<String> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > MAX_NAME || name.chars().any(char::is_control) {
        return Err(AppError::Invalid(ErrorCode::NameLength));
    }
    Ok(name.to_owned())
}

/// The administrator cannot be locked out from here.
pub fn other(user: User) -> AppResult<User> {
    if user.admin { Err(AppError::Forbidden(ErrorCode::AdminOnly)) } else { Ok(user) }
}
