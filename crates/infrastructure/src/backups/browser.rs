//! Inside the browser there is a single copy: the one from before the last big change.

use crate::AppState;
use crate::error::{ApiError, ApiResult};

pub async fn before(e: &AppState, _action: &str) -> ApiResult<()> {
    let bytes = e.db.bytes().map_err(|x| ApiError::Internal(x.to_string()))?;
    (e.keep)(&bytes).map_err(ApiError::Internal)
}
