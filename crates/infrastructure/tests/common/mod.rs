//! Helpers to test the API on a real database in a temporary folder.

#![allow(clippy::unwrap_used, dead_code)]

pub mod bank;
pub mod broker;
pub mod plum;

use axum::{
    Router,
    body::Body,
    http::{Request, StatusCode, header},
};
use http_body_util::BodyExt;
use keel_infrastructure::{
    AppState, Hub, clock::Clock, config::Config, config::PluginSites, db::Db, session, web,
};
use rusqlite::Connection;
use serde_json::{Value, json};
use std::sync::{
    Arc,
    atomic::{AtomicI64, Ordering},
};
use tempfile::TempDir;
use tower::ServiceExt;
use uuid::Uuid;

pub const PASSWORD: &str = "a made-up password";
/// March 15, 2027 at 10:00 in Bogotá.
pub const NOW: i64 = 1_805_122_800;

pub struct TestApp {
    pub app: Router,
    /// The finances of the first user.
    pub db: Db,
    pub code: String,
    pub cookie: String,
    pub clock: Arc<AtomicI64>,
    pub state: AppState,
    pub hub: Hub,
    dir: TempDir,
}

impl TestApp {
    pub async fn new() -> Self {
        let dir = tempfile::tempdir().unwrap();
        let seconds = Arc::new(AtomicI64::new(NOW));
        let source = seconds.clone();
        let clock = Clock::with(move || {
            jiff::Timestamp::from_second(source.load(Ordering::Relaxed)).unwrap()
        })
        .unwrap();
        let hub = Hub::open(config(dir.path()), clock).await.unwrap();
        let code = hub.system.write(|c| session::prepare_first_use(c)).await.unwrap().unwrap();
        let state = first(&hub).await;
        let app = web::create_app(hub.clone());
        let db = state.db.clone();
        Self { app, db, code, cookie: String::new(), clock: seconds, state, hub, dir }
    }

    async fn reopen(&mut self, config: Config) {
        self.hub = Hub::open(config, self.hub.clock.clone()).await.unwrap();
        self.state = first(&self.hub).await;
        self.db = self.state.db.clone();
        self.app = web::create_app(self.hub.clone());
    }

    /// Opens the same databases again, as when the machine restarts.
    pub async fn restart(&mut self) {
        self.reopen(config(self.dir.path())).await;
    }

    /// Moves the clock to 10:00 of a day in Bogotá and logs in again: the session may have expired.
    pub async fn go_to(&mut self, day: &str) {
        let at: jiff::Timestamp = format!("{day}T10:00:00-05:00").parse().unwrap();
        self.clock.store(at.as_second(), Ordering::Relaxed);
        self.open("/api/session", json!({ "password": PASSWORD })).await;
    }

    /// Reads the public prices from somewhere else.
    pub async fn prices_from(&mut self, url: &str) {
        self.reopen(Config { prices: Some(url.into()), ..config(self.dir.path()) }).await;
    }

    /// Reads the rates of the other currencies from somewhere else, and the public prices too.
    pub async fn rates_from(&mut self, url: &str) {
        let (prices, rates) = (Some(url.into()), Some(url.into()));
        self.reopen(Config { prices, rates, ..config(self.dir.path()) }).await;
    }

    /// Brings the official list of plugins from somewhere else.
    pub async fn plugins_from(&mut self, url: &str) {
        self.reopen(Config { plugins: Some(url.into()), ..config(self.dir.path()) }).await;
    }

    /// As when Keel is behind a proxy with TLS.
    pub async fn behind_https(&mut self) {
        self.reopen(Config { https: true, ..config(self.dir.path()) }).await;
    }

    /// Lets the assistant send its requests to somewhere else.
    pub async fn provider_at(&mut self, url: &str) {
        self.reopen(Config { providers: vec![url.into()], ..config(self.dir.path()) }).await;
    }

    /// The assistant and the Discord bot, both somewhere else.
    pub async fn bot_at(&mut self, provider: &str, discord: &str) {
        self.reopen(Config {
            providers: vec![provider.into()],
            discord: Some(discord.into()),
            ..config(self.dir.path())
        })
        .await;
    }

    /// The assistant and the Telegram bot, both somewhere else.
    pub async fn telegram_at(&mut self, provider: &str, telegram: &str) {
        self.reopen(Config {
            providers: vec![provider.into()],
            telegram: Some(telegram.into()),
            ..config(self.dir.path())
        })
        .await;
    }

    /// Invites someone, who creates the password from the app. Answers their session and their
    /// identifier.
    pub async fn guest(&self, name: &str) -> (String, String) {
        let v = self.ok("POST", "/api/users", json!({ "name": name })).await;
        let body = json!({ "code": v["code"], "password": PASSWORD, "device": "Phone" });
        let r = self.app.clone().oneshot(http_request("POST", "/api/setup", "", &body)).await;
        let r = r.unwrap();
        assert_eq!(r.status(), StatusCode::OK);
        (cookie_of(&r), v["user"]["id"].as_str().unwrap().to_owned())
    }

    pub fn folder(&self) -> &std::path::Path {
        self.dir.path()
    }

    pub async fn logged_in() -> Self {
        let mut p = Self::new().await;
        let code = p.code.clone();
        p.open("/api/setup", json!({ "code": code, "password": PASSWORD })).await;
        p
    }

    pub async fn open(&mut self, path: &str, body: Value) {
        let r = self.app.clone().oneshot(http_request("POST", path, "", &body)).await.unwrap();
        assert_eq!(r.status(), StatusCode::OK);
        self.cookie = cookie_of(&r);
    }

    pub async fn request(&self, method: &str, path: &str, body: Value) -> (StatusCode, Value) {
        let s = http_request(method, path, &self.cookie, &body);
        let r = self.app.clone().oneshot(s).await.unwrap();
        let status = r.status();
        let bytes = r.into_body().collect().await.unwrap().to_bytes();
        (status, serde_json::from_slice(&bytes).unwrap_or(Value::Null))
    }

    pub async fn ok(&self, method: &str, path: &str, body: Value) -> Value {
        let (status, v) = self.request(method, path, body).await;
        assert_eq!(status, StatusCode::OK, "{method} {path}: {v}");
        v
    }

    pub async fn account(&self, name: &str, currency: &str, balance: i64) -> String {
        let id = Uuid::now_v7().to_string();
        let c = json!({ "id": id, "name": name, "kind": "bank", "currency": currency,
            "charges_gmf": true, "opening_balance": balance, "opening_date": "2027-01-01" });
        assert_eq!(self.ok("POST", "/api/accounts", c).await["balance"], balance);
        id
    }

    pub async fn balance(&self, id: &str) -> i64 {
        let v = self.ok("GET", "/api/accounts", Value::Null).await;
        v.as_array().unwrap().iter().find(|c| c["id"] == id).unwrap()["balance"].as_i64().unwrap()
    }
}

fn cookie_of(r: &axum::response::Response) -> String {
    let c = r.headers()[header::SET_COOKIE].to_str().unwrap();
    assert!(c.contains("HttpOnly") && c.contains("SameSite=Strict"));
    c.split(';').next().unwrap().to_owned()
}

async fn first(hub: &Hub) -> AppState {
    hub.people().await.remove(0)
}

pub fn config(dir: &std::path::Path) -> Config {
    Config {
        data: dir.into(),
        backups: dir.join("backups"),
        web: dir.into(),
        port: 0,
        https: false,
        prices: None,
        rates: None,
        plugins: None,
        plugin_sites: PluginSites::Off,
        providers: vec![],
        discord: None,
        telegram: None,
    }
}

pub fn http_request(method: &str, path: &str, cookie: &str, body: &Value) -> Request<Body> {
    let body = if body.is_null() { Body::empty() } else { Body::from(body.to_string()) };
    Request::builder()
        .method(method)
        .uri(path)
        .header(header::HOST, "keel.test")
        .header(header::ORIGIN, "https://keel.test")
        .header(header::CONTENT_TYPE, "application/json")
        .header(header::COOKIE, cookie)
        .body(body)
        .unwrap()
}

pub fn tx(kind: &str, account: &str, amount: i64, date: &str) -> Value {
    json!({ "id": Uuid::now_v7().to_string(), "date": date, "kind": kind, "account_id": account,
        "to_account_id": null, "amount": amount, "to_amount": null, "category_id": null,
        "description": "", "note": "", "tags": [], "charges_gmf": false })
}

pub fn with(mut v: Value, fields: Value) -> Value {
    v.as_object_mut().unwrap().extend(fields.as_object().unwrap().clone());
    v
}

/// A file for a transaction, as the form of the app sends it.
pub fn attachment(path: &str, cookie: &str, id: &str, name: &str, bytes: &[u8]) -> Request<Body> {
    let mut body = format!(
        "--line\r\nContent-Disposition: form-data; name=\"id\"\r\n\r\n{id}\r\n--line\r\n\
         Content-Disposition: form-data; name=\"file\"; filename=\"{name}\"\r\n\
         Content-Type: text/html\r\n\r\n"
    )
    .into_bytes();
    body.extend_from_slice(bytes);
    body.extend_from_slice(b"\r\n--line--\r\n");
    let mut s = http_request("POST", path, cookie, &Value::Null);
    s.headers_mut()
        .insert(header::CONTENT_TYPE, "multipart/form-data; boundary=line".parse().unwrap());
    *s.body_mut() = Body::from(body);
    s
}

/// A form with a file, as the browser sends it.
pub fn form(path: &str, cookie: &str, file: &[u8], options: &Value) -> Request<Body> {
    let mut body = b"--boundary-line\r\nContent-Disposition: form-data; name=\"file\"; filename=\"export.zip\"\r\n\r\n".to_vec();
    body.extend_from_slice(file);
    body.extend_from_slice(
        format!("\r\n--boundary-line\r\nContent-Disposition: form-data; name=\"options\"\r\n\r\n{options}\r\n--boundary-line--\r\n")
            .as_bytes(),
    );
    let mut s = http_request("POST", path, cookie, &Value::Null);
    s.headers_mut().insert(
        header::CONTENT_TYPE,
        "multipart/form-data; boundary=boundary-line".parse().unwrap(),
    );
    *s.body_mut() = Body::from(body);
    s
}

/// Every row of every table.
pub fn dump(c: &Connection) -> String {
    let mut s = c
        .prepare("SELECT name FROM sqlite_schema WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
        .unwrap();
    let tables: Vec<String> =
        s.query_map([], |f| f.get(0)).unwrap().collect::<Result<_, _>>().unwrap();
    let mut all = String::new();
    for t in tables {
        let mut s = c.prepare(&format!("SELECT * FROM {t} ORDER BY 1, 2")).unwrap();
        let n = s.column_count();
        let mut rows = s.query([]).unwrap();
        while let Some(f) = rows.next().unwrap() {
            let cells: Vec<_> = (0..n).map(|i| f.get_ref(i).unwrap()).collect();
            all.push_str(&format!("{t} {cells:?}\n"));
        }
    }
    all
}

pub async fn state_of(db: &Db) -> String {
    db.read(|c| Ok(dump(c))).await.unwrap()
}
