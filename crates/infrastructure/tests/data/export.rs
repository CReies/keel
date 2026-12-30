//! What leaves Keel as a CSV. All data is made up.

#![allow(clippy::unwrap_used)]

use crate::common;

use axum::http::{StatusCode, header};
use common::*;
use http_body_util::BodyExt;
use serde_json::{Value, json};
use std::collections::HashMap;
use tower::ServiceExt;

async fn export(p: &TestApp, filter: &str) -> (String, Vec<HashMap<String, String>>) {
    let path = format!("/api/transactions/export?{filter}");
    let r =
        p.app.clone().oneshot(http_request("GET", &path, &p.cookie, &Value::Null)).await.unwrap();
    assert_eq!(r.status(), StatusCode::OK);
    assert_eq!(r.headers()[header::CONTENT_TYPE], "text/csv; charset=utf-8");
    assert_eq!(
        r.headers()[header::CONTENT_DISPOSITION],
        "attachment; filename=\"keel-movimientos-2027-03-15.csv\""
    );
    let bytes = r.into_body().collect().await.unwrap().to_bytes();
    let text = String::from_utf8(bytes.to_vec()).unwrap();
    let body = text.strip_prefix('\u{feff}').unwrap();
    let rows = csv::ReaderBuilder::new()
        .delimiter(b';')
        .from_reader(body.as_bytes())
        .deserialize()
        .collect::<Result<_, _>>()
        .unwrap();
    (text, rows)
}

fn cents(row: &HashMap<String, String>) -> i64 {
    row["Monto"].replace(',', "").parse().unwrap()
}

async fn sample() -> (TestApp, String, String) {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 100_000_050).await;
    let b = p.account("South; \"Wallet\"", "COP", 0).await;
    let g = with(
        tx("expense", &a, 1_234_550, "2027-03-10"),
        json!({ "category_id": "mercado", "description": "=Store; \"downtown\"", "note": "two\nlines",
            "tags": ["Trip", "Food"] }),
    );
    p.ok("POST", "/api/transactions", g).await;
    let split = with(
        tx("expense", &a, 3_000, "2027-03-11"),
        json!({ "description": "Mixed", "splits": [
            { "category_id": "mercado", "amount": 1_000 }, { "category_id": null, "amount": 2_000 }] }),
    );
    p.ok("POST", "/api/transactions", split).await;
    let t = with(
        tx("transfer", &a, 50_000_000, "2027-03-12"),
        json!({ "to_account_id": b, "charges_gmf": true, "to_date": "2027-03-13" }),
    );
    p.ok("POST", "/api/transactions", t).await;
    let gone = tx("expense", &a, 999, "2027-03-12");
    p.ok("POST", "/api/transactions", gone.clone()).await;
    let path = format!("/api/transactions/{}?version=1", gone["id"].as_str().unwrap());
    p.ok("DELETE", &path, Value::Null).await;
    (p, a, b)
}

#[tokio::test]
async fn the_rows_of_an_account_add_up_to_its_balance() {
    let (p, a, b) = sample().await;
    let (_, rows) = export(&p, "").await;
    for (id, name) in [(&a, "North Bank"), (&b, "South; \"Wallet\"")] {
        let own = rows.iter().filter(|r| r["Cuenta"] == name).map(cents).sum::<i64>();
        assert_eq!(own, p.balance(id).await, "{name}");
    }
    // Two openings, one expense, two splits and a transfer with its 4x1000. Nothing deleted.
    assert_eq!(rows.len(), 2 + 1 + 2 + 3);
}

#[tokio::test]
async fn keeps_every_detail_and_no_formula() {
    let (p, ..) = sample().await;
    let (_, rows) = export(&p, "text=store").await;
    let [r] = rows.as_slice() else { panic!("{rows:?}") };
    for (column, value) in [
        ("Fecha", "2027-03-10"),
        ("Tipo", "Gasto"),
        ("Moneda", "COP"),
        ("Monto", "-12345,50"),
        ("Categoría", "Gastos cotidianos"),
        ("Subcategoría", "Mercado"),
        ("Descripción", "'=Store; \"downtown\""),
        ("Nota", "two\nlines"),
        ("Etiquetas", "Food, Trip"),
        ("Confirmado", "No"),
    ] {
        assert_eq!(r[column], value, "{column}");
    }
    let (_, rows) = export(&p, "kind=transfer").await;
    assert_eq!(rows.iter().filter(|r| r["Subcategoría"] == "4x1000").count(), 1);
    // The money that arrived another day carries its own date.
    let arrived = rows.iter().find(|r| cents(r) > 0).unwrap();
    assert_eq!(arrived["Fecha"], "2027-03-13");
}

#[tokio::test]
async fn exports_what_the_filter_shows() {
    let (p, a, _) = sample().await;
    for (filter, n) in [
        (format!("account_id={a}"), 6),
        ("from=2027-03-11&to=2027-03-11".into(), 2),
        ("tag=trip".into(), 1),
        ("category_id=none".into(), 2),
        ("text=nothing".into(), 0),
    ] {
        assert_eq!(export(&p, &filter).await.1.len(), n, "{filter}");
    }
    let mut p = p;
    p.cookie.clear();
    let r = p.request("GET", "/api/transactions/export", Value::Null).await;
    assert_eq!(r.0, StatusCode::UNAUTHORIZED);
}

#[tokio::test]
async fn keel_reads_its_own_export() {
    let (p, a, _) = sample().await;
    let (text, rows) = export(&p, &format!("account_id={a}")).await;
    let v = p.ok("POST", "/api/imports/csv", json!({ "text": text, "options": null })).await;
    assert_eq!(v["ignored"], json!([]));
    let read: i64 =
        v["rows"].as_array().unwrap().iter().map(|r| r["amount"].as_i64().unwrap()).sum();
    assert_eq!(read, rows.iter().map(cents).sum::<i64>());
}
