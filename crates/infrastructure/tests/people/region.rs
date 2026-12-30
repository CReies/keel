//! The country, the main currency and what depends on them. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use common::{TestApp, tx, with};
use serde_json::{Value, json};

fn chile() -> Value {
    json!({ "country": "CL", "currency": "CLP", "zone": "America/Santiago", "numbers": "comma",
        "tax": null })
}

fn colombia() -> Value {
    json!({ "country": "CO", "currency": "COP", "zone": "America/Bogota", "numbers": "comma",
        "tax": { "name": "4x1000", "percent": "0.4" } })
}

async fn get_json(p: &TestApp, path: &str) -> Value {
    p.ok("GET", path, Value::Null).await
}

/// What each entry of a transaction moves, in order.
fn amounts(v: &Value) -> Vec<i64> {
    v["entries"].as_array().unwrap().iter().map(|e| e["amount"].as_i64().unwrap()).collect()
}

#[tokio::test]
async fn someone_new_chooses_where_they_are() {
    let p = TestApp::logged_in().await;
    let v = get_json(&p, "/api/region").await;
    assert_eq!((&v["chosen"], &v["region"]), (&json!(false), &colombia()));

    let v = get_json(&p, "/api/region/options?zone=America/Santiago&language=es-419").await;
    assert_eq!(v["proposal"], chile());
    assert_eq!(v["countries"].as_array().unwrap().len(), 236);
    assert!(v["currencies"].as_array().unwrap().contains(&json!("JPY")));

    let v = p.ok("PUT", "/api/region", chile()).await;
    assert_eq!((&v["chosen"], &v["tax_currency"]), (&json!(true), &json!("CLP")));
    assert_eq!(get_json(&p, "/api/region").await["region"], chile());

    let a = p.account("Banco Uno", "CLP", 10_000_00).await;
    let expense = with(tx("expense", &a, 1_000_00, "2027-03-10"), json!({ "charges_gmf": true }));
    let saved = p.ok("POST", "/api/transactions", expense).await;
    assert_eq!(amounts(&saved), [-1_000_00], "there is no tax there");
    let categories = get_json(&p, "/api/categories").await;
    assert!(!categories.as_array().unwrap().iter().any(|c| c["id"] == "gmf"));

    for bad in [
        with(chile(), json!({ "currency": "KWD" })),
        with(chile(), json!({ "country": "ZZ" })),
        with(chile(), json!({ "zone": "Mars/Base" })),
        with(chile(), json!({ "tax": { "name": "x", "percent": "0" } })),
    ] {
        let (status, _) = p.request("PUT", "/api/region", bad).await;
        assert!(status.is_client_error());
    }
    assert_eq!(get_json(&p, "/api/region").await["region"], chile());
}

#[tokio::test]
async fn the_day_is_the_one_where_the_person_lives() {
    let mut p = TestApp::logged_in().await;
    // 23:30 in Bogotá, already the next day in Santiago and in Madrid.
    let late: jiff::Timestamp = "2027-03-15T23:30:00-05:00".parse().unwrap();
    p.clock.store(late.as_second(), std::sync::atomic::Ordering::Relaxed);
    let today = async |p: &TestApp| get_json(p, "/api/summary").await["today"].clone();
    assert_eq!(today(&p).await, "2027-03-15");
    p.ok("PUT", "/api/region", chile()).await;
    assert_eq!(today(&p).await, "2027-03-16");
    // Also after a restart, and only for that person.
    p.restart().await;
    assert_eq!(today(&p).await, "2027-03-16");
    let cookie = p.cookie.clone();
    (p.cookie, _) = p.guest("Alex").await;
    assert_eq!(today(&p).await, "2027-03-15");
    assert_eq!(get_json(&p, "/api/region").await["chosen"], false);
    p.cookie = cookie;
}

#[tokio::test]
async fn changing_the_tax_does_not_touch_what_was_recorded() {
    let p = TestApp::logged_in().await;
    let a = p.account("Banco Uno", "COP", 0).await;
    let expense =
        with(tx("expense", &a, 1_000_000_00, "2027-03-10"), json!({ "charges_gmf": true }));
    let path = format!("/api/transactions/{}", expense["id"].as_str().unwrap());
    let edit = async |version: i64, fields: Value| {
        let d = with(with(expense.clone(), fields), json!({ "version": version }));
        amounts(&p.ok("PUT", &path, d).await)
    };
    assert_eq!(
        amounts(&p.ok("POST", "/api/transactions", expense.clone()).await),
        [-1_000_000_00, -4_000_00]
    );

    let half = with(colombia(), json!({ "tax": { "name": "GMF", "percent": "0.2" } }));
    p.ok("PUT", "/api/region", half).await;
    let named = get_json(&p, "/api/categories").await;
    let tax = named.as_array().unwrap().iter().find(|c| c["id"] == "gmf").unwrap();
    assert_eq!(tax["name"], "GMF");
    assert_eq!(p.balance(&a).await, -1_004_000_00);
    // A new note keeps what was charged; another amount pays the tax of now.
    assert_eq!(edit(1, json!({ "note": "x" })).await, [-1_000_000_00, -4_000_00]);
    assert_eq!(edit(2, json!({ "amount": 500_000_00 })).await, [-500_000_00, -1_000_00]);

    // Without a tax, what already had one keeps its part.
    p.ok("PUT", "/api/region", with(colombia(), json!({ "tax": null }))).await;
    assert_eq!(edit(3, json!({ "amount": 250_000_00 })).await, [-250_000_00, -500_00]);
    let gone = edit(4, json!({ "amount": 250_000_00, "charges_gmf": false })).await;
    assert_eq!(gone, [-250_000_00]);
    let new = with(tx("expense", &a, 100_00, "2027-03-11"), json!({ "charges_gmf": true }));
    assert_eq!(amounts(&p.ok("POST", "/api/transactions", new).await), [-100_00]);
}

#[tokio::test]
async fn starting_over_keeps_the_country_and_the_name_of_the_tax() {
    let p = TestApp::logged_in().await;
    let r = json!({ "country": null, "currency": "PEN", "zone": "America/Lima", "numbers": "point",
        "tax": { "name": "ITF", "percent": "0.005" } });
    p.ok("PUT", "/api/region", r.clone()).await;
    p.ok("POST", "/api/start-over", json!({})).await;
    assert_eq!(get_json(&p, "/api/region").await["region"], r);
    let categories = get_json(&p, "/api/categories").await;
    assert!(categories.as_array().unwrap().iter().any(|c| c["name"] == "ITF"));
}

#[tokio::test]
async fn the_csv_is_written_as_each_person_writes() {
    use axum::http::header;
    use http_body_util::BodyExt;
    use tower::ServiceExt;
    let p = TestApp::logged_in().await;
    let r = json!({ "country": "MX", "currency": "MXN", "zone": "America/Mexico_City",
        "numbers": "point", "tax": null });
    p.ok("PUT", "/api/region", r).await;
    p.account("Banco Uno", "MXN", 1_234_50).await;
    let r = common::http_request("GET", "/api/transactions/export", &p.cookie, &Value::Null);
    let r = p.app.clone().oneshot(r).await.unwrap();
    assert!(r.headers().contains_key(header::CONTENT_DISPOSITION));
    let bytes = r.into_body().collect().await.unwrap().to_bytes();
    let text = String::from_utf8(bytes.to_vec()).unwrap();
    assert!(text.contains(",MXN,1234.50,"), "{text}");
}
