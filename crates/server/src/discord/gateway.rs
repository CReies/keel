//! The open connection through which Discord tells what happens.

use super::api::Api;
use super::{bot, chat};
use crate::AppState;
use crate::error::{ApiError, ErrorCode};
use crate::outgoing;
use futures_util::{SinkExt, StreamExt};
use serde_json::{Value, json};
use std::sync::Arc;
use std::sync::atomic::Ordering;
use std::time::Duration;
use tokio::sync::mpsc;
use tokio::time::{Instant, sleep, timeout};
use tokio_tungstenite::{Connector, connect_async_tls_with_config, tungstenite::Message};

/// Only the private messages.
const DIRECT_MESSAGES: u64 = 1 << 12;

struct Session {
    id: String,
    url: String,
    seq: Value,
}

enum End {
    /// Something was saved in Keel: the token may be another one.
    Changed,
    /// The connection was lost. It goes on from where it was, if it can.
    Lost,
    /// Discord does not accept the token.
    Rejected,
}

/// Listens while there is a bot. If the connection is lost, it comes back by itself.
pub async fn watch(e: AppState) {
    if e.config.discord.is_none() {
        return;
    }
    // One message at a time, in order: the photo and its explanation may come separately.
    let (queue, mut messages) = mpsc::channel::<(Api, Value)>(100);
    let state = e.clone();
    tokio::spawn(async move {
        while let Some((api, m)) = messages.recv().await {
            chat::on_message(&state, &api, &m).await;
        }
    });
    let mut session: Option<Session> = None;
    let mut wait = 1;
    loop {
        let api = match bot(&e).await {
            Ok(Some(api)) if !e.discord.rejected.load(Ordering::Relaxed) => api,
            Ok(_) => {
                session = None;
                e.discord.changed.notified().await;
                continue;
            }
            Err(x) => {
                tracing::error!(error = ?x, "the Discord bot could not be read");
                sleep(Duration::from_secs(60)).await;
                continue;
            }
        };
        let started = Instant::now();
        let end = listen(&e, &api, &queue, &mut session).await;
        e.discord.connected.store(false, Ordering::Relaxed);
        match end {
            End::Changed => {
                session = None;
                wait = 1;
            }
            End::Rejected => {
                tracing::warn!("Discord does not accept the token of the bot");
                e.discord.rejected.store(true, Ordering::Relaxed);
            }
            End::Lost => {
                if started.elapsed() > Duration::from_secs(60) {
                    wait = 1;
                }
                tokio::select! {
                    () = sleep(Duration::from_secs(wait)) => {}
                    () = e.discord.changed.notified() => session = None,
                }
                wait = (wait * 2).min(300);
            }
        }
    }
}

fn connector() -> Option<Connector> {
    let roots = rustls::RootCertStore { roots: webpki_roots::TLS_SERVER_ROOTS.to_vec() };
    let config = rustls::ClientConfig::builder_with_provider(outgoing::provider())
        .with_safe_default_protocol_versions()
        .ok()?
        .with_root_certificates(roots)
        .with_no_client_auth();
    Some(Connector::Rustls(Arc::new(config)))
}

async fn listen(
    e: &AppState,
    api: &Api,
    queue: &mpsc::Sender<(Api, Value)>,
    session: &mut Option<Session>,
) -> End {
    let url = match session {
        Some(s) => s.url.clone(),
        None => match api.gateway().await {
            Ok(url) => url,
            Err(ApiError::Invalid(ErrorCode::DiscordTokenRejected)) => return End::Rejected,
            Err(_) => return End::Lost,
        },
    };
    let url = format!("{}/?v=10&encoding=json", url.trim_end_matches('/'));
    let opening = connect_async_tls_with_config(url, None, false, connector());
    let Ok(Ok((mut ws, _))) = timeout(Duration::from_secs(20), opening).await else {
        // It may be the address to resume, which no longer exists.
        *session = None;
        return End::Lost;
    };
    let mut every = Duration::from_secs(45);
    let mut beat = Box::pin(sleep(Duration::from_secs(30)));
    let mut greeted = false;
    let mut answered = true;
    let mut seq = session.as_ref().map_or(Value::Null, |s| s.seq.clone());
    loop {
        let message = tokio::select! {
            () = e.discord.changed.notified() => {
                let _ = ws.close(None).await;
                return End::Changed;
            }
            () = &mut beat => {
                // Without its greeting or without an answer to the last beat, nobody is there.
                if !greeted || !answered {
                    return End::Lost;
                }
                answered = false;
                beat = Box::pin(sleep(every));
                if ws.send(Message::text(json!({ "op": 1, "d": seq }).to_string())).await.is_err() {
                    return End::Lost;
                }
                continue;
            }
            m = ws.next() => m,
        };
        let text = match message {
            Some(Ok(Message::Text(t))) => t,
            Some(Ok(Message::Close(frame))) => {
                return match frame.map(|f| u16::from(f.code)) {
                    // The token, or something the bot is not allowed to listen to.
                    Some(4004 | 4013 | 4014) => {
                        *session = None;
                        End::Rejected
                    }
                    Some(4007 | 4009) => {
                        *session = None;
                        End::Lost
                    }
                    _ => End::Lost,
                };
            }
            Some(Ok(_)) => continue,
            Some(Err(_)) | None => return End::Lost,
        };
        let Ok(mut v) = serde_json::from_str::<Value>(&text) else { continue };
        if !v["s"].is_null() {
            seq = v["s"].take();
            if let Some(s) = session {
                s.seq = seq.clone();
            }
        }
        let reply = match v["op"].as_u64() {
            Some(10) => {
                greeted = true;
                let ms = v["d"]["heartbeat_interval"].as_u64().unwrap_or(41_250).max(100);
                every = Duration::from_millis(ms);
                beat = Box::pin(sleep(every / 2));
                match session {
                    Some(s) => json!({ "op": 6, "d":
                        { "token": api.token(), "session_id": s.id, "seq": s.seq } }),
                    None => {
                        json!({ "op": 2, "d": { "token": api.token(), "intents": DIRECT_MESSAGES,
                        "properties": { "os": "linux", "browser": "keel", "device": "keel" } } })
                    }
                }
            }
            Some(1) => json!({ "op": 1, "d": seq }),
            Some(11) => {
                answered = true;
                continue;
            }
            Some(7) => return End::Lost,
            Some(9) => {
                if v["d"] != true {
                    *session = None;
                }
                return End::Lost;
            }
            Some(0) => {
                on_event(e, api, queue, session, &seq, v);
                continue;
            }
            _ => continue,
        };
        if ws.send(Message::text(reply.to_string())).await.is_err() {
            return End::Lost;
        }
    }
}

fn on_event(
    e: &AppState,
    api: &Api,
    queue: &mpsc::Sender<(Api, Value)>,
    session: &mut Option<Session>,
    seq: &Value,
    mut v: Value,
) {
    let d = v["d"].take();
    match v["t"].as_str() {
        Some("READY") => {
            let url = d["resume_gateway_url"].as_str().filter(|u| api.is_gateway(u));
            *session = d["session_id"].as_str().zip(url).map(|(id, url)| Session {
                id: id.to_owned(),
                url: url.to_owned(),
                seq: seq.clone(),
            });
            e.discord.connected.store(true, Ordering::Relaxed);
            tracing::info!("the Discord bot is listening");
        }
        Some("RESUMED") => e.discord.connected.store(true, Ordering::Relaxed),
        Some("MESSAGE_CREATE") if chat::is_private(&d) => {
            if queue.try_send((api.clone(), d)).is_err() {
                tracing::warn!("too many Discord messages at once: one was ignored");
            }
        }
        // A button has to be answered within three seconds: it does not wait in line.
        Some("INTERACTION_CREATE") => {
            let (e, api) = (e.clone(), api.clone());
            tokio::spawn(async move { chat::on_interaction(&e, &api, &d).await });
        }
        _ => {}
    }
}

#[cfg(test)]
#[allow(clippy::unwrap_used)]
mod tests {
    use super::*;

    /// By hand, `cargo test -- --ignored`: the only one that goes out to the real Discord. It sends nothing.
    #[tokio::test]
    #[ignore = "goes out to the internet"]
    async fn the_real_discord_greets() {
        let url = "wss://gateway.discord.gg/?v=10&encoding=json";
        let (mut ws, _) =
            connect_async_tls_with_config(url, None, false, connector()).await.unwrap();
        let hello = ws.next().await.unwrap().unwrap().into_text().unwrap();
        let v: Value = serde_json::from_str(&hello).unwrap();
        assert_eq!(v["op"], 10);
        assert!(v["d"]["heartbeat_interval"].as_u64().unwrap() > 1000);
    }
}
