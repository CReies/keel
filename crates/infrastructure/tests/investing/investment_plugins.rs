//! Plugins of investments: the sites they ask, their key and the prices they bring.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::StatusCode;
use common::broker::{self, INSTALL, KEY, SITE};
use common::{TestApp, bank};
use keel_infrastructure::plugins::check;
use keel_infrastructure::prices;
use serde_json::{Value, json};
use uuid::Uuid;

const FILE: &str = "/api/plugins/file";
const KEY_PATH: &str = "/api/plugins/installed/demo-broker/key";

async fn installed(p: &TestApp) -> Value {
    p.ok("GET", "/api/plugins", Value::Null).await["installed"][0].clone()
}

#[tokio::test]
async fn its_sites_are_accepted_before_installing_it() {
    let p = TestApp::logged_in().await;
    let (_, v) = p.upload("/api/plugins/file/preview", broker::demo(json!({}))).await;
    assert_eq!(
        (&v["new_sites"], &v["plugin"]["platforms"]),
        (&json!([SITE]), &json!(["Demo Broker"]))
    );
    let (status, v) = p.upload(FILE, broker::demo(json!({}))).await;
    assert_eq!(status, StatusCode::CONFLICT);
    assert_eq!(v, json!({ "code": "plugin_new_sites", "sites": [SITE] }));
    assert_eq!(installed(&p).await, Value::Null);

    let (_, v) = p.upload(INSTALL, broker::demo(json!({}))).await;
    assert_eq!(v["prices"]["sites"], json!([SITE]));
    assert_eq!(v["prices"]["key"], json!({ "label": "API token", "state": "missing" }));
    p.ok("PUT", KEY_PATH, json!({ "key": KEY })).await;
    assert_eq!(installed(&p).await["prices"]["key"]["state"], "saved");
    // It is not written anywhere as it was typed.
    let kept: String = p
        .hub
        .system
        .read(|c| Ok(c.query_row("SELECT sealed FROM plugin_keys", [], |f| f.get(0))?))
        .await
        .unwrap();
    assert!(!kept.contains(KEY));

    // A new version that asks another site: it is said again, and the key is not for it.
    let mut prices = serde_json::from_str::<Value>(broker::MANIFEST).unwrap()["prices"].clone();
    prices["sites"] = json!([SITE, "other.example.com"]);
    let newer = broker::demo(json!({ "version": "1.1.0", "prices": prices }));
    let (_, v) = p.upload(INSTALL, newer.clone()).await;
    assert_eq!(v["sites"], json!(["other.example.com"]));
    let (_, v) = p.upload(&format!("{FILE}?sites=other.example.com"), newer).await;
    assert_eq!(v["prices"]["key"]["state"], "missing");
    p.ok("PUT", KEY_PATH, json!({ "key": KEY })).await;

    // The key goes away with its plugin.
    p.ok("DELETE", "/api/plugins/installed/demo-broker", Value::Null).await;
    let left: i64 = p
        .hub
        .system
        .read(|c| Ok(c.query_row("SELECT count(*) FROM plugin_keys", [], |f| f.get(0))?))
        .await
        .unwrap();
    assert_eq!(left, 0);
}

#[tokio::test]
async fn only_the_administrator_types_the_key() {
    let mut p = TestApp::with_broker().await;
    p.cookie = p.guest("Bob").await.0;
    let (status, v) = p.request("PUT", KEY_PATH, json!({ "key": KEY })).await;
    assert_eq!((status, &v["code"]), (StatusCode::FORBIDDEN, &json!("admin_only")));
}

#[tokio::test]
async fn a_card_that_promises_more_than_the_code_does_not_enter() {
    let p = TestApp::logged_in().await;
    // The code of a bank does not know about investments.
    let (_, v) = p.upload(INSTALL, bank::pack(broker::MANIFEST, bank::CODE)).await;
    assert_eq!(v["code"], "plugin_damaged");
    let local = json!({ "prices": { "sites": ["router.lan"], "example": "DEMO" } });
    let (_, v) = p.upload("/api/plugins/file?sites=router.lan", broker::demo(local)).await;
    assert_eq!(v["code"], "plugin_damaged");
}

fn quote(code: &str, currency: &str) -> String {
    format!("/api/prices/quote?plugin=demo-broker&code={code}&currency={currency}")
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn a_code_is_tried_before_saving_it() {
    let (p, asked) = TestApp::with_prices().await;
    let v = p.ok("GET", &quote("DEMO", "USD"), Value::Null).await;
    assert_eq!((&v["date"], &v["price"]), (&json!("2027-03-12"), &json!("12.25")));
    assert_eq!(asked.lock().unwrap()[0], ("DEMO".into(), format!("Bearer {KEY}")));
    for (path, code) in [
        (quote("OTHER", "USD"), "quote_not_found"),
        (quote("EMPTY", "USD"), "quote_not_found"),
        // One that the plugin does not understand never leaves.
        (quote("0123", "USD"), "quote_not_found"),
        (quote("DEMO", "COP"), "quote_currency"),
        (quote("A%20B", "USD"), "invalid_data"),
        ("/api/prices/quote?plugin=other&code=DEMO&currency=USD".into(), "plugin_not_found"),
    ] {
        assert_eq!(p.request("GET", &path, Value::Null).await.1["code"], code, "{path}");
    }
    assert!(!asked.lock().unwrap().iter().any(|(code, _)| code == "0123"));
    // A site that repeats the key does not tell it to the plugin.
    let v = p.request("GET", &quote("ECHO", "USD"), Value::Null).await.1;
    assert_eq!(v["currency"], "Bearer ");

    p.ok("PUT", KEY_PATH, json!({ "key": "another" })).await;
    let v = p.request("GET", &quote("DEMO", "USD"), Value::Null).await.1;
    assert_eq!(v["code"], "plugin_key_rejected");
    p.ok("PUT", KEY_PATH, json!({ "key": "" })).await;
    let v = p.request("GET", &quote("DEMO", "USD"), Value::Null).await.1;
    assert_eq!(v["code"], "plugin_key_missing");
}

/// Ten shares bought at 10, whose price is asked with the plugin.
async fn shares(p: &TestApp) -> String {
    let id = Uuid::now_v7().to_string();
    let place =
        json!({ "account_id": Uuid::now_v7().to_string(), "name": "Broker", "currency": "USD" });
    let quote = json!({ "plugin": "demo-broker", "code": "DEMO" });
    let new = json!({ "id": id, "place": place, "name": "Demo Corp", "kind": "stock",
        "fund_code": null, "quote": quote });
    assert_eq!(p.ok("POST", "/api/assets", new).await["asset"]["quote"], quote);
    let buy = json!({ "id": Uuid::now_v7().to_string(), "version": 0, "date": "2027-01-05",
        "kind": "buy", "units": "10", "amount": 100_00, "fee": 0, "fx": null });
    p.ok("PUT", &format!("/api/assets/{id}/operations"), buy).await;
    id
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn the_price_of_an_asset_arrives_by_itself() {
    let (p, asked) = TestApp::with_prices().await;
    let id = shares(&p).await;
    let path = format!("/api/assets/{id}");
    let asset = || async { p.ok("GET", &path, Value::Null).await["asset"].clone() };
    assert!(prices::sync(std::slice::from_ref(&p.state), false).await.unwrap());
    let v = asset().await;
    assert_eq!((&v["value"], &v["stale"]), (&json!(122_50), &json!(false)));

    // Nobody spends the free questions of a site: the next round does not ask again.
    prices::sync(std::slice::from_ref(&p.state), false).await.unwrap();
    assert_eq!(asked.lock().unwrap().len(), 1);
    p.ok("POST", "/api/prices/refresh", Value::Null).await;
    assert_eq!(asked.lock().unwrap().len(), 2);

    // An app from before does not know that field: it does not lose it.
    let edit = json!({ "version": 1, "name": "Demo", "kind": "stock", "fund_code": null });
    let v = p.ok("PUT", &path, edit).await;
    assert_eq!(
        (&v["asset"]["quote"]["code"], &v["asset"]["value"]),
        (&json!("DEMO"), &json!(122_50))
    );

    // Without its plugin the last price stays, and it says that it is old.
    p.ok("DELETE", "/api/plugins/installed/demo-broker", Value::Null).await;
    assert_eq!(p.ok("POST", "/api/prices/refresh", Value::Null).await, json!(false));
    let v = asset().await;
    assert_eq!((&v["value"], &v["stale"]), (&json!(122_50), &json!(true)));

    // By hand again: what the source brought goes, and it is worth what it cost.
    let edit =
        json!({ "version": 2, "name": "Demo", "kind": "stock", "fund_code": null, "quote": null });
    let v = p.ok("PUT", &path, edit).await["asset"].clone();
    assert_eq!(
        (&v["quote"], &v["value"], &v["stale"]),
        (&Value::Null, &json!(100_00), &json!(false))
    );
}

#[tokio::test]
async fn a_price_comes_from_a_single_place() {
    let p = TestApp::with_broker().await;
    let new = |fields: Value| {
        let place = json!({ "account_id": Uuid::now_v7().to_string(), "name": "Broker" });
        let asset = json!({ "id": Uuid::now_v7().to_string(), "place": place, "name": "Demo",
            "kind": "fund", "fund_code": null });
        common::with(asset, fields)
    };
    let quote = |plugin: &str, code: &str| json!({ "plugin": plugin, "code": code });
    for (fields, code) in [
        (
            json!({ "quote": quote("demo-broker", "DEMO"), "fund_code": "1-2-3-4-5" }),
            "invalid_data",
        ),
        (json!({ "quote": quote("demo-broker", "A B") }), "invalid_data"),
        (json!({ "quote": quote("other", "DEMO") }), "plugin_not_found"),
    ] {
        assert_eq!(p.request("POST", "/api/assets", new(fields)).await.1["code"], code);
    }
}

#[test]
fn whoever_makes_one_sees_what_it_asks_and_what_it_reads() {
    let dir = tempfile::tempdir().unwrap();
    let path = |name: &str| dir.path().join(name);
    let (plugin, statement, answer) = (path("a.keel"), path("a.txt"), path("a.json"));
    std::fs::write(&plugin, broker::demo(json!({}))).unwrap();
    std::fs::write(&statement, broker::january().to_string()).unwrap();
    let said = check::run(&plugin, Some(&statement)).unwrap();
    for text in [SITE, "buy 40 DEMO, fee 1.00", "Final cash: 1158.50", "35 units", "It adds up."] {
        assert!(said.contains(text), "{text}: {said}");
    }
    let prices = json!({ "prices": [{ "date": "2020-01-15", "price": "11.5" }] });
    std::fs::write(&answer, prices.to_string()).unwrap();
    let said = check::price(&plugin, "DEMO", Some(&answer)).unwrap();
    assert!(said.contains("https://prices.example.com/quote/DEMO?from="), "{said}");
    assert!(said.contains("2020-01-15  11.5") && said.contains("Prices: 1"), "{said}");
    assert!(check::price(&plugin, "0", None).unwrap().contains("does not understand"));
    assert!(check::price(&plugin, "A B", None).is_err());
}
