//! Who can use this Keel. The administrator invites and closes the door, but never sees the
//! finances of the others here: this module does not even know their databases.

use crate::Hub;
use crate::error::{ApiError, ApiResult, ErrorCode, is_duplicate};
use crate::session::{self, Admin, Person, Visitor};
use crate::web::JsonBody;
use axum::{
    Json,
    extract::{Path, State},
};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;
use uuid::Uuid;

const CODE_LASTS: i64 = 7 * 24 * 3600;
const MAX_NAME: usize = 40;

#[derive(Debug, Serialize, TS)]
#[ts(export)]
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
#[ts(export)]
pub struct Invitation {
    pub user: User,
    pub code: String,
    pub expires_at: i64,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct UserInput {
    name: String,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct UserStatus {
    active: bool,
}

/// What is written to get in, so it cannot have anything that is not seen.
fn check_name(name: &str) -> ApiResult<String> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > MAX_NAME || name.chars().any(char::is_control) {
        return Err(ApiError::Invalid(ErrorCode::NameLength));
    }
    Ok(name.to_owned())
}

fn taken(e: rusqlite::Error) -> ApiError {
    if is_duplicate(&e) { ApiError::Conflict(ErrorCode::UserNameTaken) } else { e.into() }
}

const COLUMNS: &str = "SELECT id, name, admin, active, password IS NULL FROM users";

fn user_of(f: &rusqlite::Row) -> rusqlite::Result<User> {
    Ok(User {
        id: f.get(0)?,
        name: f.get(1)?,
        admin: f.get(2)?,
        active: f.get(3)?,
        invited: f.get(4)?,
    })
}

fn find(c: &Connection, id: &str) -> ApiResult<User> {
    c.query_row(&format!("{COLUMNS} WHERE id = ?1"), [id], user_of)
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::UserNotFound))
}

/// The administrator cannot be locked out from here.
fn find_other(c: &Connection, id: &str) -> ApiResult<User> {
    let user = find(c, id)?;
    if user.admin { Err(ApiError::Forbidden(ErrorCode::AdminOnly)) } else { Ok(user) }
}

fn all(c: &Connection) -> ApiResult<Vec<User>> {
    let mut s = c.prepare(&format!("{COLUMNS} ORDER BY admin DESC, name"))?;
    Ok(s.query_map([], user_of)?.collect::<Result<_, _>>()?)
}

pub async fn list(_: Admin, State(h): State<Hub>) -> ApiResult<Json<Vec<User>>> {
    h.system.read(|c| Ok(Json(all(c)?))).await
}

fn new_code(c: &Connection, id: &str, now: i64) -> ApiResult<Invitation> {
    let expires_at = now + CODE_LASTS;
    let code = session::reset(c, id, Some(expires_at))?;
    Ok(Invitation { user: find(c, id)?, code, expires_at })
}

/// There is no open registration: whoever has the code creates the password.
pub async fn invite(
    _: Admin,
    State(h): State<Hub>,
    JsonBody(d): JsonBody<UserInput>,
) -> ApiResult<Json<Invitation>> {
    let name = check_name(&d.name)?;
    let now = h.clock.seconds();
    h.system
        .write(move |c| {
            let id = Uuid::now_v7().to_string();
            c.execute(
                "INSERT INTO users (id, name, admin, created_at) VALUES (?1, ?2, 0, ?3)",
                params![id, name, now],
            )
            .map_err(taken)?;
            Ok(Json(new_code(c, &id, now)?))
        })
        .await
}

/// For who forgot the password, or let the invitation expire. Closes its sessions.
pub async fn renew_code(
    _: Admin,
    State(h): State<Hub>,
    Path(id): Path<String>,
) -> ApiResult<Json<Invitation>> {
    let now = h.clock.seconds();
    h.system
        .write(move |c| {
            find_other(c, &id)?;
            Ok(Json(new_code(c, &id, now)?))
        })
        .await
}

/// Without access nothing is recorded by itself either. Its finances stay for when it comes back.
pub async fn set_status(
    _: Admin,
    State(h): State<Hub>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<UserStatus>,
) -> ApiResult<Json<Vec<User>>> {
    h.system
        .write(move |c| {
            find_other(c, &id)?;
            c.execute("UPDATE users SET active = ?2 WHERE id = ?1", params![id, d.active])?;
            if !d.active {
                c.execute("DELETE FROM sessions WHERE user_id = ?1", [&id])?;
            }
            Ok(Json(all(c)?))
        })
        .await
}

/// The name each one gets in with.
pub async fn rename(
    State(h): State<Hub>,
    v: Visitor,
    JsonBody(d): JsonBody<UserInput>,
) -> ApiResult<Json<Person>> {
    let name = check_name(&d.name)?;
    h.system
        .write(move |c| {
            c.execute("UPDATE users SET name = ?2 WHERE id = ?1", [&v.person.id, &name])
                .map_err(taken)?;
            Ok(Json(Person { name, ..v.person }))
        })
        .await
}

/// A user by its name or, without one, the administrator. For the commands of the server.
pub fn by_name(c: &Connection, name: Option<&str>) -> ApiResult<User> {
    let sql = format!("{COLUMNS} WHERE CASE WHEN ?1 IS NULL THEN admin = 1 ELSE name = ?1 END");
    c.query_row(&sql, [name], user_of)
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::UserNotFound))
}
