//! A made-up platform. Its statements and its site say in JSON what its plugin has to answer.

#![allow(clippy::inconsistent_digit_grouping)]

use super::{TestApp, bank, config};
use axum::{Json, Router, extract::Path, http::HeaderMap, http::StatusCode, routing::get};
use keel_infrastructure::config::{Config, PluginSites};
use serde_json::{Value, json};
use std::sync::{Arc, Mutex};

pub const MANIFEST: &str = include_str!("../plugin/investment.json");
pub const CODE: &[u8] = include_bytes!("../plugin/investment.wasm");
pub const SITE: &str = "prices.example.com";
pub const INSTALL: &str = "/api/plugins/file?sites=prices.example.com";
pub const KEY: &str = "made-up-token";

/// The plugin of the made-up platform, with changes in its card.
pub fn demo(fields: Value) -> Vec<u8> {
    let manifest = super::with(serde_json::from_str(MANIFEST).unwrap(), fields);
    bank::pack(&manifest.to_string(), CODE)
}

/// What its site was asked: the path and the key.
pub type Asked = Arc<Mutex<Vec<(String, String)>>>;

/// The site of the plugin: it only knows DEMO, in dollars, and only with its key.
pub async fn site() -> (String, Asked) {
    let asked = Asked::default();
    let seen = asked.clone();
    let quote = move |Path(code): Path<String>, h: HeaderMap| async move {
        let key = h.get("authorization").map_or("", |v| v.to_str().unwrap()).to_owned();
        seen.lock().unwrap().push((code.clone(), key.clone()));
        if key != format!("Bearer {KEY}") {
            return (StatusCode::UNAUTHORIZED, Json(Value::Null));
        }
        let price = |day: &str, price: &str| json!({ "date": day, "price": price });
        let prices = [price("2027-01-15", "11.5"), price("2027-03-12", "12.25")];
        match code.as_str() {
            "DEMO" => (StatusCode::OK, Json(json!({ "currency": "USD", "prices": prices }))),
            "ECHO" => (StatusCode::OK, Json(json!({ "currency": key, "prices": [] }))),
            "EMPTY" => (StatusCode::OK, Json(Value::Null)),
            _ => (StatusCode::NOT_FOUND, Json(Value::Null)),
        }
    };
    let app = Router::new().route(&format!("/{SITE}/quote/{{code}}"), get(quote));
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
    (url, asked)
}

impl TestApp {
    /// With the platform installed. Its site is not asked.
    pub async fn with_broker() -> Self {
        let p = Self::logged_in().await;
        let (status, v) = p.upload(INSTALL, demo(json!({}))).await;
        assert_eq!(status, StatusCode::OK, "{v}");
        p
    }

    /// The same, with its site answering and its key saved.
    pub async fn with_prices() -> (Self, Asked) {
        let mut p = Self::with_broker().await;
        let (url, asked) = site().await;
        let sites = PluginSites::Through(url);
        p.reopen(Config { plugin_sites: sites, ..config(p.dir.path()) }).await;
        p.ok("PUT", "/api/plugins/installed/demo-broker/key", json!({ "key": KEY })).await;
        (p, asked)
    }
}

/// 1,000 at the beginning, 500 that come in, 40 bought and 5 sold.
pub fn january() -> Value {
    json!({ "platform": "demo_broker", "from": "2027-01-01", "to": "2027-01-18",
        "opening_cash": 1_000_00, "final_cash": 1_158_50,
        "cash": [
            { "date": "2027-01-04", "description": "Deposit", "amount": 500_00, "kind": "transfer" },
            { "date": "2027-01-15", "description": "Interest", "amount": 50, "kind": "other" },
        ],
        "assets": [{ "code": "DEMO", "name": "Demo Corp", "kind": "stock", "units": "35" }],
        "operations": [
            { "asset": "DEMO", "date": "2027-01-05", "kind": "buy", "units": "40", "amount": 400_00, "fee": 1_00 },
            { "asset": "DEMO", "date": "2027-01-12", "kind": "sell", "units": "5", "amount": 55_00, "fee": 1_00 },
            { "asset": "DEMO", "date": "2027-01-14", "kind": "dividend", "amount": 6_00, "fee": 1_00 },
        ] })
}
