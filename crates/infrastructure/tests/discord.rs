//! The Discord bot with a simulated Discord and a simulated model: nothing goes out to the internet.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

mod common;

use axum::{
    Json, Router,
    body::Bytes,
    extract::State,
    http::{HeaderMap, StatusCode, Uri},
    response::{IntoResponse, Response},
};
use common::TestApp;
use futures_util::{SinkExt, StreamExt};
use keel_infrastructure::discord;
use serde_json::{Value, json};
use std::collections::VecDeque;
use std::sync::{Arc, Mutex, atomic::Ordering};
use std::time::Duration;
use tokio::sync::mpsc;
use tokio_tungstenite::tungstenite::{
    Message,
    protocol::{CloseFrame, frame::coding::CloseCode},
};
use uuid::Uuid;

const TOKEN: &str = "made-up-bot-token";
const ME: &str = "1001";
const STRANGER: &str = "2002";

enum Order {
    Event(&'static str, Value),
    /// The network goes down without saying goodbye.
    Cut,
    Close(u16),
}

#[derive(Clone)]
struct Fake {
    url: String,
    gateway: String,
    /// What the bot sent: messages and answers to buttons.
    sent: Arc<Mutex<Vec<(String, Value)>>>,
    /// What came through the open connection.
    frames: Arc<Mutex<Vec<Value>>>,
    orders: Arc<Mutex<Option<mpsc::UnboundedSender<Order>>>>,
    script: Arc<Mutex<VecDeque<Value>>>,
    asked: Arc<Mutex<Vec<String>>>,
    heard: Arc<Mutex<String>>,
}

impl Fake {
    async fn start() -> Self {
        let rest = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let ws = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let fake = Self {
            url: format!("http://{}", rest.local_addr().unwrap()),
            gateway: format!("ws://{}", ws.local_addr().unwrap()),
            sent: Arc::default(),
            frames: Arc::default(),
            orders: Arc::default(),
            script: Arc::default(),
            asked: Arc::default(),
            heard: Arc::default(),
        };
        let app = Router::new().fallback(answer).with_state(fake.clone());
        tokio::spawn(async move { axum::serve(rest, app).await.unwrap() });
        let f = fake.clone();
        tokio::spawn(async move {
            while let Ok((stream, _)) = ws.accept().await {
                f.clone().attend(stream).await;
            }
        });
        fake
    }

    async fn attend(self, stream: tokio::net::TcpStream) {
        let Ok(mut ws) = tokio_tungstenite::accept_async(stream).await else { return };
        let (orders, mut next) = mpsc::unbounded_channel();
        let hello = json!({ "op": 10, "d": { "heartbeat_interval": 200 } });
        ws.send(Message::text(hello.to_string())).await.unwrap();
        let mut seq = 1;
        loop {
            tokio::select! {
                order = next.recv() => match order {
                    Some(Order::Event(name, d)) => {
                        seq += 1;
                        let v = json!({ "op": 0, "t": name, "s": seq, "d": d });
                        ws.send(Message::text(v.to_string())).await.unwrap();
                    }
                    Some(Order::Close(code)) => {
                        let frame = CloseFrame { code: CloseCode::from(code), reason: "".into() };
                        let _ = ws.close(Some(frame)).await;
                        return;
                    }
                    Some(Order::Cut) | None => return,
                },
                m = ws.next() => {
                    let Some(Ok(m)) = m else { return };
                    let Message::Text(t) = m else { continue };
                    let v: Value = serde_json::from_str(&t).unwrap();
                    let reply = match v["op"].as_u64() {
                        Some(1) => json!({ "op": 11 }),
                        Some(2) => json!({ "op": 0, "t": "READY", "s": 1, "d":
                            { "session_id": "made-up", "resume_gateway_url": self.gateway } }),
                        Some(6) => json!({ "op": 0, "t": "RESUMED", "s": 1, "d": {} }),
                        _ => continue,
                    };
                    if v["op"] != 1 {
                        *self.orders.lock().unwrap() = Some(orders.clone());
                    }
                    self.frames.lock().unwrap().push(v);
                    ws.send(Message::text(reply.to_string())).await.unwrap();
                }
            }
        }
    }

    fn order(&self, o: Order) {
        assert!(self.orders.lock().unwrap().as_ref().unwrap().send(o).is_ok());
    }

    fn writes(&self, user: &str, id: &str, content: &str, attachments: Value) {
        let d = json!({ "id": id, "channel_id": "77", "content": content,
            "author": { "id": user, "username": "made.up", "global_name": "Alex" },
            "attachments": attachments });
        self.order(Order::Event("MESSAGE_CREATE", d));
    }

    fn presses(&self, user: &str, button: &str, form: Value) {
        let mut data = json!({ "custom_id": button });
        if !form.is_null() {
            data["components"] = form;
        }
        let d = json!({ "id": "55", "token": "aW50.made-up_1", "type": 3, "user": { "id": user },
            "data": data });
        self.order(Order::Event("INTERACTION_CREATE", d));
    }

    fn model_says(&self, text: &str) {
        self.script.lock().unwrap().push_back(json!({ "role": "assistant", "content": text }));
    }

    /// One turn of the model that proposes and then says something.
    fn model_proposes(&self, arguments: Value) {
        let call = json!({ "id": "c1", "type": "function", "function":
            { "name": "propose_transaction", "arguments": arguments.to_string() } });
        let v = json!({ "role": "assistant", "content": "", "tool_calls": [call] });
        self.script.lock().unwrap().push_back(v);
        self.model_says("Revisa y confirma.");
    }

    /// Waits for that many things sent since the last time, and takes them.
    async fn take(&self, n: usize) -> Vec<Value> {
        until(|| self.sent.lock().unwrap().len() >= n).await;
        let got: Vec<_> = self.sent.lock().unwrap().drain(..).map(|(_, v)| v).collect();
        assert_eq!(got.len(), n, "{got:#?}");
        got
    }

    /// Nothing else is sent for a while.
    async fn silent(&self) {
        tokio::time::sleep(Duration::from_millis(300)).await;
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

async fn answer(State(f): State<Fake>, uri: Uri, headers: HeaderMap, body: Bytes) -> Response {
    let path = uri.path().to_owned();
    if path == "/audio/transcriptions" {
        return Json(json!({ "text": *f.heard.lock().unwrap() })).into_response();
    }
    if path == "/chat/completions" {
        f.asked.lock().unwrap().push(String::from_utf8_lossy(&body).into_owned());
        let said = f.script.lock().unwrap().pop_front().unwrap();
        return Json(json!({ "choices": [{ "message": said }],
            "usage": { "prompt_tokens": 1000, "completion_tokens": 100 } }))
        .into_response();
    }
    // The files of Discord have a public address: the token does not travel to them.
    if path.starts_with("/files/") {
        assert!(!headers.contains_key("authorization"));
        let photo: &[u8] = &[0xFF, 0xD8, 0xFF, 1, 2, 3];
        let file = if path.ends_with("photo") { photo } else { b"OggS a made-up recording" };
        return file.to_vec().into_response();
    }
    if headers["authorization"] != format!("Bot {TOKEN}").as_str() {
        return (StatusCode::UNAUTHORIZED, Json(json!({ "code": 0 }))).into_response();
    }
    let v = match path.as_str() {
        "/applications/@me" => {
            json!({ "id": "900", "name": "App", "bot": { "username": "Banker" } })
        }
        "/gateway/bot" => json!({ "url": f.gateway }),
        p if p.ends_with("/typing") => json!({}),
        _ => {
            f.sent.lock().unwrap().push((path, serde_json::from_slice(&body).unwrap()));
            json!({ "id": "1" })
        }
    };
    Json(v).into_response()
}

async fn connected(p: &TestApp) -> Value {
    for _ in 0..500 {
        let s = p.ok("GET", "/api/discord", Value::Null).await;
        if s["connected"] == true {
            return s;
        }
        tokio::time::sleep(Duration::from_millis(10)).await;
    }
    panic!("the bot did not connect");
}

/// With the bot listening, but without anybody linked.
async fn listening() -> (TestApp, Fake) {
    let fake = Fake::start().await;
    let mut p = TestApp::logged_in().await;
    p.bot_at(&fake.url, &fake.url).await;
    let settings = json!({ "provider": "compatible", "url": fake.url, "model": "made-up",
        "key": "made-up-key", "reads_images": true,
        "price": { "input": 100_000, "cached": 10_000, "output": 500_000 },
        "voice": { "url": fake.url, "model": "listener", "price": 4_500 },
        "monthly_limit": 5_000_000, "keep_days": null, "accepted": true });
    p.ok("PUT", "/api/assistant", settings).await;
    tokio::spawn(discord::watch(p.hub.clone()));
    p.ok("PUT", "/api/discord", json!({ "token": TOKEN })).await;
    connected(&p).await;
    (p, fake)
}

async fn linked() -> (TestApp, Fake, String) {
    let (p, f) = listening().await;
    let s = p.ok("GET", "/api/discord", Value::Null).await;
    f.writes(ME, "1", s["code"].as_str().unwrap(), json!([]));
    f.take(1).await;
    let cash = account(&p, "Efectivo", "cash").await;
    (p, f, cash)
}

async fn account(p: &TestApp, name: &str, kind: &str) -> String {
    let id = Uuid::now_v7().to_string();
    let a = json!({ "id": id, "name": name, "kind": kind, "currency": "COP",
        "charges_gmf": false, "opening_balance": 100_000_00, "opening_date": "2027-01-01" });
    p.ok("POST", "/api/accounts", a).await;
    id
}

async fn count(p: &TestApp) -> usize {
    let v = p.ok("GET", "/api/transactions?kind=expense", Value::Null).await;
    v["transactions"].as_array().unwrap().len()
}

fn lunch() -> Value {
    json!({ "kind": "expense", "amount": "25000", "account": "Efectivo", "description": "Lunch" })
}

/// The identifier of a button, by what it says.
fn button(message: &Value, label: &str) -> String {
    let all = message["components"][0]["components"].as_array().unwrap();
    all.iter().find(|b| b["label"] == label).unwrap()["custom_id"].as_str().unwrap().to_owned()
}

#[tokio::test]
async fn only_answers_whoever_writes_the_code() {
    let (p, f) = listening().await;
    let s = p.ok("GET", "/api/discord", Value::Null).await;
    assert_eq!((&s["bot_name"], &s["linked"]), (&json!("Banker"), &Value::Null));
    assert!(s["invite"].as_str().unwrap().contains("client_id=900&scope=bot&permissions=0"));
    // The token is neither shown nor saved as it is.
    assert!(!s.to_string().contains(TOKEN));
    let kept: String = p
        .hub
        .system
        .read(|c| Ok(c.query_row("SELECT token FROM discord_bot", [], |f| f.get(0))?))
        .await
        .unwrap();
    assert!(!kept.contains(TOKEN));
    let hello = f.frames.lock().unwrap()[0].clone();
    assert_eq!((&hello["op"], &hello["d"]["intents"]), (&json!(2), &json!(4096)));

    f.writes(STRANGER, "1", "hello", json!([]));
    assert!(f.take(1).await[0]["content"].as_str().unwrap().contains("código"));
    f.writes(ME, "2", s["code"].as_str().unwrap(), json!([]));
    assert!(f.take(1).await[0]["content"].as_str().unwrap().contains("ya te reconozco"));
    let s = p.ok("GET", "/api/discord", Value::Null).await;
    assert_eq!((&s["linked"], &s["code"]), (&json!("Alex"), &Value::Null));

    f.writes(STRANGER, "3", "How much do they have?", json!([]));
    f.silent().await;
    assert!(f.asked.lock().unwrap().is_empty());

    // Another code changes the person, and it does not last forever.
    let s = p.ok("POST", "/api/discord/code", Value::Null).await;
    p.clock.fetch_add(16 * 60, Ordering::Relaxed);
    f.writes(STRANGER, "4", s["code"].as_str().unwrap(), json!([]));
    f.silent().await;
    assert_eq!(p.ok("GET", "/api/discord", Value::Null).await["linked"], "Alex");
}

#[tokio::test]
async fn a_message_ends_in_a_single_transaction() {
    let (p, f, cash) = linked().await;
    f.model_proposes(lunch());
    f.writes(ME, "10", "Lunch, 25.000 in cash", json!([]));
    let sent = f.take(2).await;
    let (said, card) = (&sent[0], &sent[1]);
    assert_eq!(said["content"], "Revisa y confirma.");
    assert_eq!(said["allowed_mentions"], json!({ "parse": [] }));
    let embed = &card["embeds"][0];
    assert_eq!(embed["title"], "Gasto: $ 25.000");
    let text = embed["description"].as_str().unwrap();
    assert!(text.contains("**Cuenta:** Efectivo") && text.contains("Lunch"), "{text}");
    assert_eq!(p.balance(&cash).await, 100_000_00);

    // Discord may repeat an event: nothing is asked nor proposed again.
    f.writes(ME, "10", "Lunch, 25.000 in cash", json!([]));
    f.silent().await;

    let confirm = button(card, "Confirmar");
    f.presses(STRANGER, &confirm, Value::Null);
    let v = &f.take(1).await[0];
    assert_eq!((&v["type"], &v["data"]["flags"]), (&json!(4), &json!(64)));
    assert_eq!(count(&p).await, 0);

    f.presses(ME, &confirm, Value::Null);
    f.presses(ME, &confirm, Value::Null);
    for v in f.take(2).await {
        assert_eq!(
            (&v["type"], &v["data"]["embeds"][0]["footer"]["text"]),
            (&json!(7), &json!("Guardado"))
        );
    }
    assert_eq!((count(&p).await, p.balance(&cash).await), (1, 75_000_00));

    // The same again: it warns. And it can be cancelled.
    f.model_proposes(lunch());
    f.writes(ME, "11", "Lunch, 25.000 in cash", json!([]));
    let again = f.take(2).await.remove(1);
    let text = again["embeds"][0]["description"].as_str().unwrap();
    assert!(text.contains("Puede estar repetido"), "{text}");
    f.presses(ME, &button(&again, "Cancelar"), Value::Null);
    let v = &f.take(1).await[0]["data"];
    assert_eq!(
        (&v["embeds"][0]["footer"]["text"], &v["components"]),
        (&json!("Cancelado"), &json!([]))
    );

    f.presses(ME, &confirm.replace("c:", "u:"), Value::Null);
    assert_eq!(f.take(1).await[0]["data"]["embeds"][0]["footer"]["text"], "Eliminado");
    assert_eq!((count(&p).await, p.balance(&cash).await), (0, 100_000_00));
}

#[tokio::test]
async fn understands_photos_and_recordings() {
    let (p, f, cash) = linked().await;
    f.model_proposes(lunch());
    let photo = json!([{ "content_type": "image/jpeg", "size": 6, "url": format!("{}/files/photo", f.url) }]);
    f.writes(ME, "20", "", photo);
    let card = f.take(2).await.remove(1);
    f.presses(ME, &button(&card, "Confirmar"), Value::Null);
    assert!(f.take(1).await[0].to_string().contains("**Adjuntos:** 1 foto"));
    assert!(f.asked.lock().unwrap()[0].contains("data:image/jpeg;base64,"));
    let v = p.ok("GET", "/api/transactions?kind=expense", Value::Null).await;
    assert_eq!(v["transactions"][0]["files"][0]["mime"], "image/jpeg");

    *f.heard.lock().unwrap() = "Bread, eight thousand in cash".into();
    f.model_proposes(json!({ "kind": "expense", "amount": "8000", "account": "Efectivo", "description": "Bread" }));
    let voice = json!([{ "content_type": "audio/ogg", "size": 24, "duration_secs": 3.4,
        "url": format!("{}/files/voice", f.url) }]);
    f.writes(ME, "21", "", voice);
    let sent = f.take(3).await;
    assert_eq!(sent[0]["content"], "Entendí: «Bread, eight thousand in cash»");
    f.presses(ME, &button(&sent[2], "Confirmar"), Value::Null);
    f.take(1).await;
    assert_eq!((count(&p).await, p.balance(&cash).await), (2, 67_000_00));

    // A file from somewhere else is not even asked for, and another kind of file is explained.
    for (kind, url) in
        [("image/jpeg", "http://127.0.0.1:9/files/photo"), ("application/pdf", &f.url)]
    {
        f.writes(ME, kind, "", json!([{ "content_type": kind, "size": 6, "url": url }]));
        assert!(f.take(1).await[0]["content"].as_str().unwrap().contains("Solo entiendo"));
    }
}

#[tokio::test]
async fn corrects_by_writing_and_with_the_form() {
    let (p, f, cash) = linked().await;
    let bank = account(&p, "Bank", "bank").await;
    for i in 0..30 {
        let c = json!({ "id": Uuid::now_v7().to_string(), "name": format!("Extra {i}"), "kind": "expense",
            "parent_id": null });
        p.ok("POST", "/api/categories", c).await;
    }
    f.model_proposes(lunch());
    f.writes(ME, "30", "Lunch, 25.000 in cash", json!([]));
    let first = f.take(2).await.remove(1);
    let mut fixed = lunch();
    (fixed["amount"], fixed["corrects"]) = (json!("22000"), json!(1));
    f.model_proposes(fixed);
    f.writes(ME, "31", "no, 22.000", json!([]));
    let card = f.take(2).await.remove(1);
    f.presses(ME, &button(&first, "Confirmar"), Value::Null);
    assert!(f.take(1).await[0]["data"]["content"].as_str().unwrap().contains("ya se resolvió"));

    let edit = button(&card, "Editar");
    f.presses(ME, &edit, Value::Null);
    let modal = f.take(1).await.remove(0);
    let fields = modal["data"]["components"].as_array().unwrap();
    assert_eq!((&modal["type"], fields.len()), (&json!(9), 5));
    assert_eq!(fields[0]["component"]["value"], "22.000");
    for field in fields {
        assert_eq!(field["type"], 18);
        if let Some(options) = field["component"]["options"].as_array() {
            assert!((1..=25).contains(&options.len()));
            assert_eq!(options.iter().filter(|o| o["default"] == true).count(), 1);
        }
    }
    let send = |amount: &str, date: &str| {
        let text = |id: &str, v: &str| json!({ "type": 18, "component": { "type": 4, "custom_id": id, "value": v } });
        let pick = |id: &str, v: &str| json!({ "type": 18, "component": { "type": 3, "custom_id": id, "values": [v] } });
        let form = json!([
            text("amount", amount),
            text("description", "Dinner"),
            text("date", date),
            pick("account", &bank),
            pick("category", "none")
        ]);
        f.presses(ME, &edit.replace("e:", "m:"), form);
    };
    for (amount, date, why) in [
        ("lots", "2027-03-14", "monto"),
        ("5.000", "someday", "fecha"),
        ("5.000", "2027-03-16", "todavía no llega"),
    ] {
        send(amount, date);
        let v = &f.take(1).await[0]["data"];
        assert!(v["flags"] == 64 && v["content"].as_str().unwrap().contains(why), "{v}");
    }
    send("18.500", "14/03/2027");
    let v = f.take(1).await.remove(0);
    let embed = &v["data"]["embeds"][0];
    assert_eq!((&v["type"], &embed["title"]), (&json!(7), &json!("Gasto: $ 18.500")));
    assert!(embed["description"].as_str().unwrap().contains("**Cuenta:** Bank"));
    // It was only corrected: it still has to be confirmed.
    assert_eq!(count(&p).await, 0);
    f.presses(ME, &button(&v["data"], "Confirmar"), Value::Null);
    f.take(1).await;
    assert_eq!((p.balance(&cash).await, p.balance(&bank).await), (100_000_00, 81_500_00));
    let t =
        p.ok("GET", "/api/transactions?kind=expense", Value::Null).await["transactions"][0].clone();
    assert_eq!(
        (&t["description"], &t["date"], &t["assistant"]),
        (&json!("Dinner"), &json!("2027-03-14"), &json!(true))
    );
}

#[tokio::test]
async fn the_conversation_is_the_same_one_seen_in_the_web() {
    let (p, f, _) = linked().await;
    let ask = async |id: &str, text: &str| {
        f.model_says("Listo.");
        f.writes(ME, id, text, json!([]));
        f.take(1).await;
    };
    ask("40", "First").await;
    ask("41", "Second").await;
    assert_eq!(p.ok("GET", "/api/conversations", Value::Null).await.as_array().unwrap().len(), 1);
    f.writes(ME, "42", "Nueva", json!([]));
    f.take(1).await;
    ask("43", "Third").await;
    p.clock.fetch_add(7 * 60 * 60, Ordering::Relaxed);
    ask("44", "Fourth").await;
    let all = p.ok("GET", "/api/conversations", Value::Null).await;
    let titles: Vec<_> =
        all.as_array().unwrap().iter().map(|c| c["title"].as_str().unwrap()).collect();
    assert_eq!(titles, ["Fourth", "Third", "First"]);
    assert_eq!(f.asked.lock().unwrap().len(), 4);
}

#[tokio::test]
async fn at_the_limit_a_button_goes_on() {
    let (p, f, _) = linked().await;
    let mut s = p.ok("GET", "/api/assistant", Value::Null).await["settings"].clone();
    (s["monthly_limit"], s["accepted"]) = (json!(0), json!(true));
    for extra in ["key", "voice"] {
        s[extra] = Value::Null;
    }
    p.ok("PUT", "/api/assistant", s).await;
    f.writes(ME, "50", "Hello", json!([]));
    let v = f.take(1).await.remove(0);
    f.presses(ME, &button(&v, "Seguir usándolo este mes"), Value::Null);
    f.take(1).await;
    f.model_says("Hola.");
    f.writes(ME, "51", "Hello", json!([]));
    assert_eq!(f.take(1).await[0]["content"], "Hola.");
}

#[tokio::test]
async fn comes_back_by_itself_and_notices_a_token_that_no_longer_works() {
    let (p, f, _) = linked().await;
    until(|| f.frames.lock().unwrap().iter().filter(|v| v["op"] == 1).count() >= 2).await;
    f.order(Order::Cut);
    until(|| f.frames.lock().unwrap().iter().any(|v| v["op"] == 6)).await;
    let resumed = f.frames.lock().unwrap().iter().find(|v| v["op"] == 6).unwrap()["d"].clone();
    assert_eq!((&resumed["session_id"], &resumed["seq"]), (&json!("made-up"), &json!(2)));
    connected(&p).await;
    f.model_says("Aquí sigo.");
    f.writes(ME, "60", "Hello?", json!([]));
    assert_eq!(f.take(1).await[0]["content"], "Aquí sigo.");

    f.order(Order::Close(4004));
    let mut s = Value::Null;
    for _ in 0..500 {
        s = p.ok("GET", "/api/discord", Value::Null).await;
        if s["rejected"] == true {
            break;
        }
        tokio::time::sleep(Duration::from_millis(10)).await;
    }
    assert_eq!((&s["rejected"], &s["connected"]), (&json!(true), &json!(false)));

    // A wrong one is not saved. The right one connects again, with the same person.
    let (status, v) = p.request("PUT", "/api/discord", json!({ "token": "another" })).await;
    assert_eq!(
        (status, &v["code"]),
        (StatusCode::UNPROCESSABLE_ENTITY, &json!("discord_token_rejected"))
    );
    p.ok("PUT", "/api/discord", json!({ "token": TOKEN })).await;
    assert_eq!(connected(&p).await["linked"], "Alex");

    let s = p.ok("DELETE", "/api/discord", Value::Null).await;
    assert_eq!((&s["token"], &s["linked"]), (&json!("missing"), &Value::Null));
    for _ in 0..500 {
        if p.ok("GET", "/api/discord", Value::Null).await["connected"] == false {
            return;
        }
        tokio::time::sleep(Duration::from_millis(10)).await;
    }
    panic!("it is still connected");
}

#[tokio::test]
async fn corrects_what_was_already_confirmed() {
    let (p, f, cash) = linked().await;
    f.model_proposes(lunch());
    f.writes(ME, "40", "Lunch, 25.000 in cash", json!([]));
    let card = f.take(2).await.remove(1);
    f.presses(ME, &button(&card, "Confirmar"), Value::Null);
    f.take(1).await;
    let mut fixed = lunch();
    (fixed["amount"], fixed["corrects"]) = (json!("30000"), json!(1));
    f.model_proposes(fixed);
    f.writes(ME, "41", "edit it, it was 30.000", json!([]));
    let card = f.take(2).await.remove(1);
    let footer = card["embeds"][0]["footer"]["text"].as_str().unwrap();
    assert!(footer.contains("cambia el que ya guardaste"), "{footer}");
    f.presses(ME, &button(&card, "Confirmar"), Value::Null);
    let v = f.take(1).await.remove(0);
    assert_eq!((count(&p).await, p.balance(&cash).await), (1, 70_000_00));
    f.presses(ME, &button(&v["data"], "Dejarlo como estaba"), Value::Null);
    f.take(1).await;
    assert_eq!((count(&p).await, p.balance(&cash).await), (1, 75_000_00));
}

#[tokio::test]
async fn one_bot_answers_each_one_about_their_own_finances() {
    let (mut p, f, cash) = linked().await;
    let (guest, _) = p.guest("Guest").await;
    let admin = std::mem::replace(&mut p.cookie, guest);
    // The bot is of the installation: a guest does not see its token nor change it, only links it.
    let s = p.ok("GET", "/api/discord", Value::Null).await;
    assert_eq!((&s["linked"], &s["code"]), (&Value::Null, &Value::Null));
    for (method, body) in [("PUT", json!({ "token": TOKEN })), ("DELETE", Value::Null)] {
        assert_eq!(p.request(method, "/api/discord", body).await.0, StatusCode::FORBIDDEN);
    }
    let theirs = account(&p, "Efectivo", "cash").await;
    let s = p.ok("POST", "/api/discord/code", Value::Null).await;
    f.writes(STRANGER, "1", s["code"].as_str().unwrap(), json!([]));
    f.take(1).await;
    // Each one pays for their own assistant, and the guest has not set it up.
    f.writes(STRANGER, "2", "Lunch, 25.000 in cash", json!([]));
    assert!(f.take(1).await[0]["content"].as_str().unwrap().contains("Falta configurar tu Banker"));
    assert!(f.asked.lock().unwrap().is_empty());

    let settings = json!({ "provider": "compatible", "url": f.url, "model": "made-up",
        "key": "made-up-key", "reads_images": true,
        "price": { "input": 100_000, "cached": 10_000, "output": 500_000 }, "voice": null,
        "monthly_limit": 5_000_000, "keep_days": null, "accepted": true });
    p.ok("PUT", "/api/assistant", settings).await;
    f.model_proposes(lunch());
    f.writes(STRANGER, "3", "Lunch, 25.000 in cash", json!([]));
    let confirm = button(&f.take(2).await[1], "Confirmar");
    // The other one is linked too, but that proposal does not exist for them.
    f.presses(ME, &confirm, Value::Null);
    let v = f.take(1).await.remove(0);
    assert!(v["data"]["content"].as_str().unwrap().contains("ya se resolvió"), "{v}");
    f.presses(STRANGER, &confirm, Value::Null);
    f.take(1).await;
    assert_eq!((count(&p).await, p.balance(&theirs).await), (1, 75_000_00));
    let guest = std::mem::replace(&mut p.cookie, admin);
    assert_eq!((count(&p).await, p.balance(&cash).await), (0, 100_000_00));
    assert_eq!(p.ok("GET", "/api/conversations", Value::Null).await, json!([]));

    // Unlinked, the bot no longer knows them. The administrator goes on.
    let admin = std::mem::replace(&mut p.cookie, guest);
    p.ok("DELETE", "/api/discord/link", Value::Null).await;
    f.writes(STRANGER, "4", "Hello", json!([]));
    f.silent().await;
    f.presses(STRANGER, &confirm.replace("c:", "u:"), Value::Null);
    assert_eq!(f.take(1).await[0]["data"]["flags"], 64);
    p.cookie = admin;
    f.model_says("Hola.");
    f.writes(ME, "5", "Hello", json!([]));
    assert_eq!(f.take(1).await[0]["content"], "Hola.");
}
