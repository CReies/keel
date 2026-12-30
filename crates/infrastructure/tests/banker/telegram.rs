//! The Telegram bot with a simulated Telegram and a simulated model: nothing goes out to the internet.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::{
    Json, Router,
    body::Bytes,
    extract::State,
    http::{StatusCode, Uri},
    response::{IntoResponse, Response},
};
use common::TestApp;
use keel_infrastructure::telegram;
use serde_json::{Value, json};
use std::collections::VecDeque;
use std::sync::{
    Arc, Mutex,
    atomic::{AtomicBool, AtomicI64, Ordering},
};
use std::time::Duration;

const TOKEN: &str = "900:made-up_token";
const ME: i64 = 1001;
const STRANGER: i64 = 2002;

#[derive(Clone, Default)]
struct Fake {
    url: String,
    updates: Arc<Mutex<Vec<Value>>>,
    last: Arc<AtomicI64>,
    /// The method and what the bot sent with it.
    sent: Arc<Mutex<Vec<(String, Value)>>>,
    script: Arc<Mutex<VecDeque<Value>>>,
    asked: Arc<Mutex<Vec<String>>>,
    revoked: Arc<AtomicBool>,
}

impl Fake {
    async fn start() -> Self {
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        let fake = Self { url, ..Self::default() };
        let app = Router::new().fallback(answer).with_state(fake.clone());
        tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
        fake
    }

    fn happens(&self, mut update: Value) {
        update["update_id"] = (self.last.fetch_add(1, Ordering::Relaxed) + 1).into();
        self.updates.lock().unwrap().push(update);
    }

    fn writes(&self, user: i64, id: i64, content: Value) {
        let mut m = json!({ "message_id": id, "from": { "id": user, "first_name": "Alex" },
            "chat": { "id": user, "type": "private" } });
        m.as_object_mut().unwrap().extend(content.as_object().unwrap().clone());
        self.happens(json!({ "message": m }));
    }

    fn presses(&self, user: i64, data: &str) {
        self.happens(json!({ "callback_query": { "id": "q1", "from": { "id": user },
            "message": { "message_id": 500, "chat": { "id": user, "type": "private" } },
            "data": data } }));
    }

    fn model_proposes(&self, amount: &str) {
        let arguments = json!({ "kind": "expense", "amount": amount, "account": "Efectivo",
            "description": "Lunch" });
        let call = json!({ "id": "c1", "type": "function", "function":
            { "name": "propose_transaction", "arguments": arguments.to_string() } });
        self.script.lock().unwrap().extend([
            json!({ "role": "assistant", "content": "", "tool_calls": [call] }),
            json!({ "role": "assistant", "content": "**Revisa** y confirma." }),
        ]);
    }

    /// Waits for that many things sent since the last time, and takes them.
    async fn take(&self, n: usize) -> Vec<(String, Value)> {
        until(|| self.sent.lock().unwrap().len() >= n).await;
        let got: Vec<_> = self.sent.lock().unwrap().drain(..).collect();
        assert_eq!(got.len(), n, "{got:#?}");
        got
    }

    async fn says(&self) -> String {
        self.take(1).await[0].1["text"].as_str().unwrap().to_owned()
    }

    async fn silent(&self) {
        tokio::time::sleep(Duration::from_millis(400)).await;
        assert!(self.sent.lock().unwrap().is_empty(), "{:?}", self.sent.lock().unwrap());
    }
}

async fn until(ready: impl Fn() -> bool) {
    for _ in 0..500 {
        if ready() {
            return;
        }
        tokio::time::sleep(Duration::from_millis(10)).await;
    }
    panic!("it never happened");
}

async fn answer(State(f): State<Fake>, uri: Uri, body: Bytes) -> Response {
    let path = uri.path().to_owned();
    if path == "/chat/completions" {
        f.asked.lock().unwrap().push(String::from_utf8_lossy(&body).into_owned());
        let said = f.script.lock().unwrap().pop_front().unwrap();
        return Json(json!({ "choices": [{ "message": said }],
            "usage": { "prompt_tokens": 1000, "completion_tokens": 100 } }))
        .into_response();
    }
    if path == "/audio/transcriptions" {
        return Json(json!({ "text": "Bread, eight thousand in cash" })).into_response();
    }
    if let Some(file) = path.strip_prefix(&format!("/file/bot{TOKEN}/")) {
        let photo: &[u8] = &[0xFF, 0xD8, 0xFF, 1, 2, 3];
        return if file == "photos/a.jpg" { photo } else { b"OggS a made-up recording" }
            .to_vec()
            .into_response();
    }
    let method = path.strip_prefix(&format!("/bot{TOKEN}/"));
    let Some(method) = method.filter(|_| !f.revoked.load(Ordering::Relaxed)) else {
        let no = json!({ "ok": false, "error_code": 401, "description": "Unauthorized" });
        return (StatusCode::UNAUTHORIZED, Json(no)).into_response();
    };
    let sent: Value = serde_json::from_slice(&body).unwrap();
    let result = match method {
        "getMe" => json!({ "id": 900, "is_bot": true, "username": "made_up_bot" }),
        "getUpdates" => {
            let offset = sent["offset"].as_i64().unwrap();
            f.updates.lock().unwrap().retain(|u| u["update_id"].as_i64().unwrap() >= offset);
            let mut left = if sent["timeout"] == 0 { 0 } else { 100 };
            while f.updates.lock().unwrap().is_empty() && left > 0 {
                tokio::time::sleep(Duration::from_millis(10)).await;
                left -= 1;
            }
            Value::Array(f.updates.lock().unwrap().clone())
        }
        "getFile" => {
            let photo = sent["file_id"].as_str().unwrap().starts_with("photo");
            json!({ "file_path": if photo { "photos/a.jpg" } else { "voice/a.oga" } })
        }
        "sendChatAction" | "deleteWebhook" => json!(true),
        _ => {
            f.sent.lock().unwrap().push((method.to_owned(), sent));
            json!({ "message_id": 500 })
        }
    };
    Json(json!({ "ok": true, "result": result })).into_response()
}

async fn status(p: &TestApp) -> Value {
    p.ok("GET", "/api/telegram", Value::Null).await
}

/// With the bot listening, but without anybody linked.
async fn listening() -> (TestApp, Fake) {
    let fake = Fake::start().await;
    let mut p = TestApp::logged_in().await;
    p.telegram_at(&fake.url, &fake.url).await;
    let settings = json!({ "provider": "compatible", "url": fake.url, "model": "made-up",
        "key": "made-up-key", "reads_images": true,
        "price": { "input": 100_000, "cached": 10_000, "output": 500_000 },
        "voice": { "url": fake.url, "model": "listener", "price": 4_500 },
        "monthly_limit": 5_000_000, "keep_days": null, "accepted": true });
    p.ok("PUT", "/api/assistant", settings).await;
    tokio::spawn(telegram::watch(p.hub.clone()));
    p.ok("PUT", "/api/telegram", json!({ "token": TOKEN })).await;
    for _ in 0..500 {
        if status(&p).await["connected"] == true {
            return (p, fake);
        }
        tokio::time::sleep(Duration::from_millis(10)).await;
    }
    panic!("the bot did not connect");
}

async fn linked() -> (TestApp, Fake) {
    let (p, f) = listening().await;
    let code = status(&p).await["code"].as_str().unwrap().to_owned();
    f.writes(ME, 1, json!({ "text": format!("/start {code}") }));
    assert!(f.says().await.contains("ya te reconozco"));
    p.account("Efectivo", "COP", 100_000_00).await;
    (p, f)
}

async fn count(p: &TestApp) -> usize {
    let v = p.ok("GET", "/api/transactions?kind=expense", Value::Null).await;
    v["transactions"].as_array().unwrap().len()
}

/// What each button of a message sends, with what it says.
fn buttons(message: &Value) -> Vec<(String, String)> {
    let rows = message["reply_markup"]["inline_keyboard"].as_array().unwrap();
    let text = |v: &Value| v.as_str().unwrap().to_owned();
    let all = rows.iter().flat_map(|r| r.as_array().unwrap());
    all.map(|b| (text(&b["text"]), text(&b["callback_data"]))).collect()
}

#[tokio::test]
async fn only_answers_in_private_whoever_opens_the_link() {
    let (p, f) = listening().await;
    let s = status(&p).await;
    assert_eq!((&s["bot_name"], &s["linked"]), (&json!("made_up_bot"), &Value::Null));
    let code = s["code"].as_str().unwrap();
    assert_eq!(s["invite"], format!("https://t.me/made_up_bot?start={code}"));
    assert!(!s.to_string().contains(TOKEN));

    f.writes(STRANGER, 1, json!({ "text": "hello" }));
    assert!(f.says().await.contains("código"));
    // In a group everyone would see it: not even the code is read.
    f.happens(json!({ "message": { "message_id": 2, "from": { "id": ME, "first_name": "Alex" },
        "chat": { "id": -5, "type": "group" }, "text": code } }));
    f.silent().await;
    f.writes(ME, 3, json!({ "text": format!("/start {code}") }));
    assert!(f.says().await.contains("ya te reconozco"));
    let s = status(&p).await;
    assert_eq!(
        (&s["linked"], &s["code"], &s["invite"]),
        (&json!("Alex"), &Value::Null, &Value::Null)
    );

    f.writes(STRANGER, 4, json!({ "text": "How much do they have?" }));
    f.silent().await;
    assert!(f.asked.lock().unwrap().is_empty());

    // Each service has its own links, and someone else cannot change the bot.
    assert_eq!(p.ok("GET", "/api/discord", Value::Null).await["linked"], Value::Null);
    p.ok("DELETE", "/api/telegram/link", Value::Null).await;
    f.writes(ME, 5, json!({ "text": "hello" }));
    f.silent().await;
}

#[tokio::test]
async fn a_message_ends_in_a_single_transaction() {
    let (p, f) = linked().await;
    f.model_proposes("25000");
    f.writes(ME, 10, json!({ "text": "Lunch, 25.000 in cash" }));
    let sent = f.take(2).await;
    assert_eq!(sent[0].1["text"], "Revisa y confirma.");
    assert_eq!(sent[0].1["link_preview_options"]["is_disabled"], true);
    let card = &sent[1].1;
    let text = card["text"].as_str().unwrap();
    assert!(text.starts_with("Gasto: $ 25.000\n") && text.contains("Cuenta: Efectivo"), "{text}");
    let all = buttons(card);
    assert_eq!(all.iter().map(|b| b.0.as_str()).collect::<Vec<_>>(), ["Confirmar", "Cancelar"]);
    assert!(all.iter().all(|b| b.1.len() <= 64));

    // The same message again is not asked again.
    f.writes(ME, 10, json!({ "text": "Lunch, 25.000 in cash" }));
    f.silent().await;

    f.presses(STRANGER, &all[0].1);
    let (method, v) = f.take(1).await.remove(0);
    assert_eq!(
        (method.as_str(), &v["text"]),
        ("answerCallbackQuery", &json!("Este bot es privado."))
    );
    assert_eq!(count(&p).await, 0);

    f.presses(ME, &all[0].1);
    let sent = f.take(2).await;
    assert_eq!(
        (sent[0].0.as_str(), sent[1].0.as_str()),
        ("editMessageText", "answerCallbackQuery")
    );
    assert!(sent[0].1["text"].as_str().unwrap().contains("Guardado."));
    assert_eq!((&sent[0].1["message_id"], &sent[1].1["text"]), (&json!(500), &Value::Null));
    f.presses(ME, &all[0].1);
    f.take(2).await;
    assert_eq!(count(&p).await, 1);

    f.presses(ME, &buttons(&sent[0].1)[0].1);
    let sent = f.take(2).await;
    assert!(sent[0].1["text"].as_str().unwrap().contains("Eliminado."));
    assert_eq!((count(&p).await, buttons(&sent[0].1).len()), (0, 0));
}

#[tokio::test]
async fn understands_albums_and_recordings() {
    let (p, f) = linked().await;
    f.model_proposes("25000");
    let photo = |n: i64| {
        json!([{ "file_id": "small", "file_size": 3 },
        { "file_id": format!("photo{n}"), "file_size": 6 }])
    };
    f.writes(ME, 20, json!({ "photo": photo(1), "media_group_id": "a", "caption": "Lunch" }));
    f.writes(ME, 21, json!({ "photo": photo(2), "media_group_id": "a" }));
    let card = f.take(2).await.remove(1).1;
    assert_eq!(f.asked.lock().unwrap()[0].matches("data:image/jpeg;base64,").count(), 2);
    f.presses(ME, &buttons(&card)[0].1);
    f.take(2).await;
    let v = p.ok("GET", "/api/transactions?kind=expense", Value::Null).await;
    assert_eq!(v["transactions"][0]["files"].as_array().unwrap().len(), 2);

    f.model_proposes("8000");
    let voice = json!({ "file_id": "voice", "duration": 3, "mime_type": "audio/ogg" });
    f.writes(ME, 22, json!({ "voice": voice }));
    let sent = f.take(3).await;
    assert_eq!(sent[0].1["text"], "Entendí: «Bread, eight thousand in cash»");

    for (n, other) in [
        json!({ "sticker": { "file_id": "s" } }),
        json!({ "document": { "file_id": "d", "mime_type": "application/pdf", "file_size": 9 } }),
        json!({ "voice": { "file_id": "v", "mime_type": "audio/ogg", "file_size": 21_000_000 } }),
    ]
    .into_iter()
    .enumerate()
    {
        f.writes(ME, 30 + i64::try_from(n).unwrap(), other);
        assert!(f.says().await.contains("Solo entiendo"));
    }
}

#[tokio::test]
async fn notices_a_token_that_no_longer_works() {
    let (p, f) = linked().await;
    f.revoked.store(true, Ordering::Relaxed);
    for _ in 0..500 {
        if status(&p).await["rejected"] == true {
            break;
        }
        tokio::time::sleep(Duration::from_millis(10)).await;
    }
    assert_eq!(status(&p).await["rejected"], true);
    let (_, v) = p.request("PUT", "/api/telegram", json!({ "token": "901:other" })).await;
    assert_eq!(v["code"], "telegram_token_rejected");

    // With a good one it goes on, and whoever was linked still is.
    f.revoked.store(false, Ordering::Relaxed);
    p.ok("PUT", "/api/telegram", json!({ "token": TOKEN })).await;
    f.script.lock().unwrap().push_back(json!({ "role": "assistant", "content": "Hola." }));
    f.writes(ME, 40, json!({ "text": "Hello" }));
    assert_eq!(f.says().await, "Hola.");
    let v = p.ok("DELETE", "/api/telegram", Value::Null).await;
    assert_eq!((&v["token"], &v["linked"]), (&json!("missing"), &Value::Null));
}
