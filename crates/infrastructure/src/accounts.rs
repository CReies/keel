use crate::error::{ApiError, ApiResult, ErrorCode, is_duplicate};
use crate::sqlite::Sqlite;
use jiff::civil::Date;
pub use keel_application::accounts::{
    self as application, Account, AccountKind, NewAccount, for_rules,
};
use rusqlite::Connection;

/// For operations that still own the SQLite transaction.
pub fn find(c: &Connection, id: &str, today: Date) -> ApiResult<Account> {
    Ok(application::find(&Sqlite(c), id, today)?)
}

pub fn save_unique(r: rusqlite::Result<usize>) -> ApiResult<usize> {
    r.map_err(|e| {
        if is_duplicate(&e) { ApiError::Conflict(ErrorCode::AccountNameTaken) } else { e.into() }
    })
}

pub fn all(c: &Connection, today: Date) -> ApiResult<Vec<Account>> {
    Ok(application::all(&Sqlite(c), today)?)
}

pub fn insert(c: &Connection, d: &NewAccount, now: i64) -> ApiResult<()> {
    Ok(application::insert(&Sqlite(c), d, now)?)
}
