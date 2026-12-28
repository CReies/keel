//! Brings the official list and what is in it. Nothing about whoever asks is sent.

use super::Shelf;
use super::package::{self, MAX_SIZE};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::outgoing;
use crate::sqlite::db::in_thread;
use keel_application::error::AppError;
use keel_application::plugins::Package;
use keel_application::plugins::official::{Entry, OfficialList, entries};
use std::sync::LazyLock;
use std::time::Duration;

static AGENT: LazyLock<ureq::Agent> =
    LazyLock::new(|| outgoing::private_agent(Duration::from_secs(25)));

fn unavailable(detail: impl std::fmt::Display) -> ApiError {
    tracing::warn!(%detail, "the official list of plugins could not be read");
    ApiError::Conflict(ErrorCode::PluginListUnavailable)
}

fn bring(url: &str) -> ApiResult<Vec<u8>> {
    let mut answer = AGENT.get(url).call().map_err(unavailable)?;
    if !answer.status().is_success() {
        return Err(unavailable(answer.status()));
    }
    answer.body_mut().with_config().limit(MAX_SIZE as u64).read_to_vec().map_err(unavailable)
}

fn list(base: &str) -> ApiResult<Vec<Entry>> {
    let list: OfficialList =
        serde_json::from_slice(&bring(&format!("{base}/index.json"))?).map_err(unavailable)?;
    Ok(entries(list))
}

impl Shelf {
    pub async fn official(&self) -> ApiResult<Vec<Entry>> {
        let Some(base) = self.list.clone() else {
            return Err(ApiError::Conflict(ErrorCode::PluginListUnavailable));
        };
        in_thread(move || list(&base)).await
    }

    /// The one of the list, once it is known to be exactly the one that was reviewed.
    pub async fn bring(&self, id: &str) -> ApiResult<Package> {
        let entry = self.official().await?.into_iter().find(|e| e.manifest.id == id);
        let entry = entry.ok_or(ApiError::NotFound(ErrorCode::PluginNotFound))?;
        let base = self.list.clone().unwrap_or_default();
        in_thread(move || {
            let file = bring(&format!("{base}/{}", entry.file))?;
            if package::fingerprint(&file) != entry.sha256 {
                return Err(ApiError::Conflict(ErrorCode::PluginChanged));
            }
            let package = package::open(&file).map_err(AppError::from)?;
            // Its card is the one that was seen before installing it.
            if package.manifest != entry.manifest {
                return Err(ApiError::Conflict(ErrorCode::PluginChanged));
            }
            Ok(package)
        })
        .await
    }
}
