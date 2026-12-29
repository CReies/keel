//! Asks Telegram what happened, again and again. Each question waits there until something does.

use super::api::Api;
use super::{bot, buttons, chat};
use crate::Hub;
use crate::chats::Service;
use crate::error::{ApiError, ErrorCode};
use serde_json::Value;
use std::sync::atomic::Ordering;
use std::time::Duration;
use tokio::time::sleep;

/// Listens while there is a bot. If the connection is lost, it comes back by itself.
pub async fn watch(h: Hub) {
    let link = Service::Telegram.link(&h);
    if Service::Telegram.base(&h.config).is_none() {
        return;
    }
    let mut lines = chat::Lines::default();
    let (mut offset, mut wait) = (0, 1);
    loop {
        let api = match bot(&h).await {
            Ok(Some(api)) if !link.rejected.load(Ordering::Relaxed) => api,
            Ok(_) => {
                link.connected.store(false, Ordering::Relaxed);
                link.changed.notified().await;
                offset = 0;
                continue;
            }
            Err(x) => {
                tracing::error!(error = ?x, "the Telegram bot could not be read");
                sleep(Duration::from_secs(60)).await;
                continue;
            }
        };
        // The first answer comes at once: it tells that the bot is listening.
        let hurry = !link.connected.load(Ordering::Relaxed);
        let updates = tokio::select! {
            updates = api.updates(offset, hurry) => updates,
            () = link.changed.notified() => {
                // It may be another bot, which counts on its own.
                link.connected.store(false, Ordering::Relaxed);
                (offset, wait) = (0, 1);
                continue;
            }
        };
        match updates {
            Ok(list) => {
                if hurry {
                    tracing::info!("the Telegram bot is listening");
                }
                link.connected.store(true, Ordering::Relaxed);
                wait = 1;
                offset = list
                    .iter()
                    .filter_map(|u| u["update_id"].as_i64())
                    .fold(offset, |o, id| o.max(id + 1));
                for u in list {
                    attend(&h, &mut lines, &api, u).await;
                }
            }
            Err(ApiError::Invalid(ErrorCode::TelegramTokenRejected)) => {
                tracing::warn!("Telegram does not accept the token of the bot");
                link.rejected.store(true, Ordering::Relaxed);
            }
            Err(_) => {
                link.connected.store(false, Ordering::Relaxed);
                tokio::select! {
                    () = sleep(Duration::from_secs(wait)) => {}
                    () = link.changed.notified() => offset = 0,
                }
                wait = (wait * 2).min(300);
            }
        }
    }
}

async fn attend(h: &Hub, lines: &mut chat::Lines, api: &Api, mut u: Value) {
    if u["message"].is_object() {
        chat::on_message(h, lines, api.clone(), u["message"].take()).await;
    } else if u["callback_query"].is_object() {
        // A button does not wait for what is being answered.
        let (h, api, q) = (h.clone(), api.clone(), u["callback_query"].take());
        tokio::spawn(async move { buttons::on_button(&h, &api, &q).await });
    }
}
