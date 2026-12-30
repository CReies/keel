use super::occurrences::catch_up;
use crate::Hub;
use std::time::Duration;

/// Checks at startup and every few minutes, so nothing depends on the machine being on at midnight.
pub async fn watch(h: Hub) {
    loop {
        for e in h.people().await {
            match catch_up(&e).await {
                Ok(0) => {}
                Ok(n) => tracing::info!(n, "scheduled transactions recorded"),
                Err(x) => tracing::error!(error = %x, "scheduled transactions failed"),
            }
        }
        tokio::time::sleep(Duration::from_secs(5 * 60)).await;
    }
}
