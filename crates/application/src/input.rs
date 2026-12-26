//! What every use case asks of what someone types.

use crate::error::{AppError, AppResult, ErrorCode};
use jiff::civil::Date;
use uuid::Uuid;

/// Devices create the identifiers. The same one may arrive written in another way.
pub fn check_id(id: &str) -> AppResult<String> {
    Uuid::parse_str(id)
        .map(|u| u.hyphenated().to_string())
        .map_err(|_| AppError::Invalid(ErrorCode::InvalidId))
}

pub fn check_date(date: Date) -> AppResult<()> {
    if (1990..=2100).contains(&date.year()) {
        Ok(())
    } else {
        Err(AppError::Invalid(ErrorCode::DateOutOfRange))
    }
}

pub fn check_name(name: &str) -> AppResult<String> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > 60 {
        return Err(AppError::Invalid(ErrorCode::NameLength));
    }
    Ok(name.to_owned())
}
