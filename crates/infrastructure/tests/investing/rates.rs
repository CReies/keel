//! What each currency is worth in the main one, wherever it comes from. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::{Json, Router, extract::Query, routing::get};
use common::{TestApp, tx, with};
use keel_infrastructure::prices;
use serde_json::{Value, json};
use std::collections::HashMap;
use std::sync::{Arc, Mutex};
use uuid::Uuid;

fn colombia() -> Value {
    json!({ "country": "CO", "currency": "COP", "zone": "America/Bogota", "numbers": "comma",
        "tax": { "name": "4x1000", "percent": "0.4" } })
}

async fn get_json(p: &TestApp, path: &str) -> Value {
    p.ok("GET", path, Value::Null).await
}

type Asked = Arc<Mutex<Vec<String>>>;

/// The official dollar and the rates between any two currencies.
async fn source(asked: Asked) -> String {
    let dollar = get(|| async {
        Json(json!([{ "valor": "4000.00", "vigenciadesde": "2027-03-13T00:00:00.000" }]))
    });
    let rates = get(move |Query(q): Query<HashMap<String, String>>| async move {
        let pair = format!("{}/{}", q["base"], q["quotes"]);
        asked.lock().unwrap().push(format!("{pair} {}", q["from"]));
        assert_eq!(q.len(), 3, "only the currencies and the date");
        let rate = match pair.as_str() {
            "EUR/COP" => 4_321.5,
            "EUR/USD" => 1.0803,
            "JPY/COP" => 26.123_456_789_1,
            _ => return Err(axum::http::StatusCode::UNPROCESSABLE_ENTITY),
        };
        Ok(Json(
            json!([{ "date": "2027-03-12", "base": q["base"], "quote": q["quotes"], "rate": rate }]),
        ))
    });
    let app = Router::new().route("/32sa-8pi3.json", dollar).route("/v2/rates", rates);
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
    url
}

/// `currency rate source`, of each one known today.
async fn known(p: &TestApp) -> Vec<String> {
    let v = get_json(p, "/api/rates").await;
    let one = |r: &Value| {
        [&r["currency"], &r["rate"], &r["source"]].map(|x| x.as_str().unwrap()).join(" ")
    };
    v.as_array().unwrap().iter().map(one).collect()
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn each_currency_has_its_rate_in_the_main_one() {
    let asked = Asked::default();
    let mut p = TestApp::logged_in().await;
    p.rates_from(&source(asked.clone()).await).await;
    for (name, currency) in [("Uno", "COP"), ("Two", "USD"), ("Drei", "EUR"), ("Yon", "JPY")] {
        p.account(name, currency, 1_000_00).await;
    }
    let sync =
        async |p: &TestApp| prices::sync(std::slice::from_ref(&p.state), true).await.unwrap();
    assert!(sync(&p).await);
    // The dollar is still the official one.
    assert_eq!(
        known(&p).await,
        ["USD 4000 official", "EUR 4321.5 official", "JPY 26.12345679 official"]
    );
    assert_eq!(*asked.lock().unwrap(), ["EUR/COP 2026-02-08", "JPY/COP 2026-02-08"]);

    // What is typed by hand is worth more, and stays the next time, which only asks for the last days.
    let typed = json!({ "currency": "EUR", "date": "2027-03-12", "rate": "4300" });
    p.ok("PUT", "/api/rates", typed).await;
    asked.lock().unwrap().clear();
    assert!(sync(&p).await);
    assert_eq!(known(&p).await[1], "EUR 4300 manual");
    assert_eq!(asked.lock().unwrap()[1], "JPY/COP 2027-03-05");

    // In dollars the peso is the same official rate, turned around, and nothing else is mixed.
    let us = json!({ "country": "US", "currency": "USD", "zone": "America/New_York",
        "numbers": "point", "tax": null });
    p.ok("PUT", "/api/region", us).await;
    assert!(known(&p).await.is_empty());
    assert!(!sync(&p).await, "nobody knows the yen in dollars");
    assert_eq!(known(&p).await, ["COP 0.00025 official", "EUR 1.0803 official"]);

    // And back, everything is where it was.
    p.ok("PUT", "/api/region", colombia()).await;
    assert_eq!(known(&p).await[1], "EUR 4300 manual");
}

#[tokio::test]
async fn the_totals_follow_the_main_currency_and_the_transactions_stay() {
    let p = TestApp::logged_in().await;
    let cop = p.account("Banco Uno", "COP", 5_000_000_00).await;
    let usd = p.account("Dollars", "USD", 1_000_00).await;
    for (account, amount) in [(&cop, 80_000_00), (&usd, 20_00)] {
        p.ok("POST", "/api/transactions", tx("expense", account, amount, "2027-03-10")).await;
    }
    let rate = |date: &str, rate: &str| json!({ "currency": "USD", "date": date, "rate": rate });
    p.ok("PUT", "/api/rates", rate("2027-03-01", "4000")).await;
    let asset = Uuid::now_v7().to_string();
    let place =
        json!({ "account_id": Uuid::now_v7().to_string(), "name": "Broker", "currency": "USD" });
    p.ok(
        "POST",
        "/api/assets",
        json!({ "id": asset, "place": place, "name": "Made up", "kind": "stock", "fund_code": null }),
    )
    .await;
    let buy = json!({ "id": Uuid::now_v7().to_string(), "version": 0, "date": "2027-03-02",
        "kind": "buy", "units": "10", "amount": 100_00, "fee": 0, "fx": null });
    p.ok("PUT", &format!("/api/assets/{asset}/operations"), buy).await;
    p.ok("PUT", "/api/rates", rate("2027-03-10", "4100")).await;

    let codes = async |path: &str, list: &str| -> Vec<String> {
        let v = get_json(&p, path).await;
        let v = if list.is_empty() { v } else { v[list].clone() };
        v.as_array().unwrap().iter().map(|c| c["currency"].as_str().unwrap().into()).collect()
    };
    let gain =
        async || get_json(&p, &format!("/api/assets/{asset}")).await["asset"]["local"].clone();
    assert_eq!(codes("/api/summary", "currencies").await, ["COP", "USD"]);
    assert_eq!(codes("/api/trends", "").await, ["COP", "USD"]);
    assert_eq!(gain().await, json!({ "asset": 0, "currency": 10_000_00 }));

    let before = get_json(&p, "/api/transactions").await;
    let dollars = with(colombia(), json!({ "currency": "USD" }));
    assert_eq!(p.ok("PUT", "/api/region", dollars).await["tax_currency"], "COP");
    assert_eq!(codes("/api/summary", "currencies").await, ["USD", "COP"]);
    assert_eq!(codes("/api/trends", "").await, ["USD", "COP"]);
    assert_eq!(gain().await, Value::Null, "it is already in the main one");
    assert_eq!(get_json(&p, "/api/transactions").await, before);

    // In euros, the rate of the purchase is the one of that day in euros, not the one in pesos.
    p.ok("PUT", "/api/region", with(colombia(), json!({ "currency": "EUR" }))).await;
    assert_eq!(gain().await, Value::Null);
    p.ok("PUT", "/api/rates", rate("2027-03-01", "0.9")).await;
    p.ok("PUT", "/api/rates", rate("2027-03-10", "0.95")).await;
    assert_eq!(gain().await, json!({ "asset": 0, "currency": 5_00 }));
}
