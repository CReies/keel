use axum::{
    Json,
    http::StatusCode,
    response::{IntoResponse, Response},
};
use keel_application::error::AppError;
pub use keel_application::error::ErrorCode;
use keel_domain::{money::AmountOutOfRange, transactions::TransactionError};
use thiserror::Error;

pub type ApiResult<T> = Result<T, ApiError>;

/// The same as [`AppError`], for the modules that still mix routes, rules and SQL: only here can it
/// come from SQLite and become an answer.
#[derive(Debug, Error)]
pub enum ApiError {
    #[error("invalid: {0:?}")]
    Invalid(ErrorCode),
    #[error("no session")]
    NoSession,
    #[error("forbidden: {0:?}")]
    Forbidden(ErrorCode),
    #[error("not found: {0:?}")]
    NotFound(ErrorCode),
    #[error("conflict: {0:?}")]
    Conflict(ErrorCode),
    #[error("too many attempts: {0} seconds left")]
    TooManyAttempts(i64),
    #[error("internal error: {0}")]
    Internal(String),
}

impl IntoResponse for ApiError {
    fn into_response(self) -> Response {
        let (status, code) = match self {
            Self::Invalid(code) => (StatusCode::UNPROCESSABLE_ENTITY, code),
            Self::NoSession => (StatusCode::UNAUTHORIZED, ErrorCode::NoSession),
            Self::Forbidden(code) => (StatusCode::FORBIDDEN, code),
            Self::NotFound(code) => (StatusCode::NOT_FOUND, code),
            Self::Conflict(code) => (StatusCode::CONFLICT, code),
            Self::TooManyAttempts(seconds) => {
                (StatusCode::TOO_MANY_REQUESTS, ErrorCode::TooManyAttempts { seconds })
            }
            Self::Internal(detail) => {
                tracing::error!(%detail, "internal error");
                (StatusCode::INTERNAL_SERVER_ERROR, ErrorCode::Internal)
            }
        };
        (status, Json(code)).into_response()
    }
}

impl From<rusqlite::Error> for ApiError {
    fn from(e: rusqlite::Error) -> Self {
        Self::Internal(e.to_string())
    }
}

impl From<AppError> for ApiError {
    fn from(e: AppError) -> Self {
        match e {
            AppError::Invalid(x) => Self::Invalid(x),
            AppError::Forbidden(x) => Self::Forbidden(x),
            AppError::NotFound(x) => Self::NotFound(x),
            AppError::Conflict(x) => Self::Conflict(x),
            AppError::TooManyAttempts(x) => Self::TooManyAttempts(x),
            AppError::Internal(x) => Self::Internal(x),
            AppError::NoSession => Self::NoSession,
        }
    }
}

impl From<ApiError> for AppError {
    fn from(e: ApiError) -> Self {
        match e {
            ApiError::Invalid(x) => Self::Invalid(x),
            ApiError::Forbidden(x) => Self::Forbidden(x),
            ApiError::NotFound(x) => Self::NotFound(x),
            ApiError::Conflict(x) => Self::Conflict(x),
            ApiError::TooManyAttempts(x) => Self::TooManyAttempts(x),
            ApiError::Internal(x) => Self::Internal(x),
            ApiError::NoSession => Self::NoSession,
        }
    }
}

impl From<TransactionError> for ApiError {
    fn from(e: TransactionError) -> Self {
        AppError::from(e).into()
    }
}

impl From<AmountOutOfRange> for ApiError {
    fn from(e: AmountOutOfRange) -> Self {
        AppError::from(e).into()
    }
}

/// `true` if the error comes from a UNIQUE constraint.
pub fn is_duplicate(e: &rusqlite::Error) -> bool {
    matches!(e, rusqlite::Error::SqliteFailure(f, _)
        if f.extended_code.get() == rusqlite::ffi::SQLITE_CONSTRAINT_UNIQUE)
}
