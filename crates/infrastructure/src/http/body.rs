use crate::error::{ApiError, ErrorCode};
use axum::{
    Json,
    extract::{FromRequest, rejection::JsonRejection},
};

/// JSON whose parsing error answers in the same format as the others.
#[derive(FromRequest)]
#[from_request(via(Json), rejection(ApiError))]
pub struct JsonBody<T>(pub T);

impl From<JsonRejection> for ApiError {
    fn from(r: JsonRejection) -> Self {
        tracing::debug!(detail = %r.body_text(), "request rejected");
        ApiError::Invalid(ErrorCode::InvalidData)
    }
}
