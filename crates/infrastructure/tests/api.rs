//! The whole API on a real database in a temporary folder. All data is made up.

#![allow(clippy::unwrap_used)]

mod common;

use axum::http::{StatusCode, header};
use common::*;
use keel_infrastructure::session;
use serde_json::{Value, json};
use std::sync::atomic::Ordering;
use tower::ServiceExt;

#[tokio::test]
async fn without_a_session_there_is_no_data() {
    let p = TestApp::new().await;
    for path in ["accounts", "categories", "transactions", "suggestions", "summary", "trends"] {
        let (status, v) = p.request("GET", &format!("/api/{path}"), Value::Null).await;
        assert_eq!(status, StatusCode::UNAUTHORIZED);
        assert_eq!(v["code"], "no_session");
    }
    let v = p.ok("GET", "/api/session", Value::Null).await;
    let version = env!("CARGO_PKG_VERSION");
    assert_eq!(
        v,
        json!({ "configured": false, "active": false, "user": null, "version": version })
    );
}

#[tokio::test]
async fn first_use_requires_the_code_and_happens_once() {
    let mut p = TestApp::new().await;
    let wrong = json!({ "code": "0000000000", "password": PASSWORD });
    assert_eq!(p.request("POST", "/api/setup", wrong).await.0, StatusCode::UNPROCESSABLE_ENTITY);
    let code = p.code.clone();
    let short = json!({ "code": code, "password": "short" });
    assert_eq!(p.request("POST", "/api/setup", short).await.0, StatusCode::UNPROCESSABLE_ENTITY);
    let good = json!({ "code": code, "password": PASSWORD });
    p.open("/api/setup", good.clone()).await;
    assert_eq!(p.ok("GET", "/api/session", Value::Null).await["active"], true);
    assert_eq!(p.request("POST", "/api/setup", good).await.0, StatusCode::UNPROCESSABLE_ENTITY);
}

#[tokio::test]
async fn limits_attempts_and_recovers() {
    let mut p = TestApp::logged_in().await;
    for _ in 0..5 {
        let r = p.request("POST", "/api/session", json!({ "password": "other" })).await;
        assert_eq!(r.0, StatusCode::UNPROCESSABLE_ENTITY);
    }
    let r = p.request("POST", "/api/session", json!({ "password": PASSWORD })).await;
    assert_eq!(r.0, StatusCode::TOO_MANY_REQUESTS);
    p.clock.fetch_add(61, Ordering::Relaxed);
    p.open("/api/session", json!({ "password": PASSWORD })).await;
}

#[tokio::test]
async fn whoever_fails_on_purpose_does_not_stop_a_known_browser() {
    let p = TestApp::logged_in().await;
    let login = |cookie: &str, password: &str| {
        let s = http_request("POST", "/api/session", cookie, &json!({ "password": password }));
        p.app.clone().oneshot(s)
    };
    let r = login("", PASSWORD).await.unwrap();
    let known = r.headers().get_all("set-cookie").iter().map(|v| v.to_str().unwrap());
    let known = known.filter_map(|v| v.split(';').next()).find(|v| v.starts_with("keel_known"));
    let known = known.unwrap().to_owned();
    for _ in 0..5 {
        login("", "other").await.unwrap();
    }
    assert_eq!(login("", PASSWORD).await.unwrap().status(), StatusCode::TOO_MANY_REQUESTS);
    let forged = login("keel_known=00ff", PASSWORD).await.unwrap();
    assert_eq!(forged.status(), StatusCode::TOO_MANY_REQUESTS);
    assert_eq!(login(&known, PASSWORD).await.unwrap().status(), StatusCode::OK);
    // It is not a way to try without end.
    for _ in 0..5 {
        login(&known, "other").await.unwrap();
    }
    assert_eq!(login(&known, PASSWORD).await.unwrap().status(), StatusCode::TOO_MANY_REQUESTS);
}

#[tokio::test]
async fn the_session_ends_on_logout_and_on_expiry() {
    let mut p = TestApp::logged_in().await;
    p.ok("DELETE", "/api/session", Value::Null).await;
    assert_eq!(p.request("GET", "/api/accounts", Value::Null).await.0, StatusCode::UNAUTHORIZED);
    p.open("/api/session", json!({ "password": PASSWORD })).await;
    p.ok("GET", "/api/accounts", Value::Null).await;
    p.clock.fetch_add(30 * 24 * 3600, Ordering::Relaxed);
    assert_eq!(p.request("GET", "/api/accounts", Value::Null).await.0, StatusCode::UNAUTHORIZED);
}

#[tokio::test]
async fn the_session_of_a_phone_is_renewed_and_can_be_closed_from_elsewhere() {
    const DAY: i64 = 24 * 3600;
    let mut p = TestApp::logged_in().await;
    let browser = p.cookie.clone();
    p.open("/api/session", json!({ "password": PASSWORD, "device": "  Test phone  " })).await;
    let list = p.ok("GET", "/api/devices", Value::Null).await;
    assert_eq!(list.as_array().unwrap().len(), 1);
    assert_eq!(list[0]["name"], "Test phone");
    assert_eq!(list[0]["seen_at"], NOW);
    // Used every two months, it lasts more than any fixed term.
    for n in 1..=4 {
        p.clock.fetch_add(60 * DAY, Ordering::Relaxed);
        p.ok("GET", "/api/accounts", Value::Null).await;
        let list = p.ok("GET", "/api/devices", Value::Null).await;
        assert_eq!(list[0]["seen_at"], NOW + n * 60 * DAY);
    }
    // A browser is not renewed.
    let phone = std::mem::replace(&mut p.cookie, browser);
    assert_eq!(p.request("GET", "/api/accounts", Value::Null).await.0, StatusCode::UNAUTHORIZED);
    p.open("/api/session", json!({ "password": PASSWORD, "device": " " })).await;
    let list = p.ok("GET", "/api/devices", Value::Null).await;
    assert_eq!(list.as_array().unwrap().len(), 1);
    let id = list[0]["id"].as_str().unwrap();
    assert_eq!(p.ok("DELETE", &format!("/api/devices/{id}"), Value::Null).await, json!([]));
    p.ok("GET", "/api/accounts", Value::Null).await;
    p.cookie = phone;
    assert_eq!(p.request("GET", "/api/accounts", Value::Null).await.0, StatusCode::UNAUTHORIZED);
}

#[tokio::test]
async fn a_forgotten_phone_expires() {
    let mut p = TestApp::logged_in().await;
    p.open("/api/session", json!({ "password": PASSWORD, "device": "Test phone" })).await;
    p.clock.fetch_add(90 * 24 * 3600, Ordering::Relaxed);
    assert_eq!(p.request("GET", "/api/accounts", Value::Null).await.0, StatusCode::UNAUTHORIZED);
}

#[tokio::test]
async fn reset_invalidates_sessions_and_keeps_data() {
    let mut p = TestApp::logged_in().await;
    let id = p.account("North Bank", "COP", 5_000_000).await;
    let user = p.state.user.to_string();
    p.hub.system.write(move |c| session::reset(c, &user, None)).await.unwrap();
    assert_eq!(p.request("GET", "/api/accounts", Value::Null).await.0, StatusCode::UNAUTHORIZED);
    let code = p.hub.system.write(|c| session::prepare_first_use(c)).await.unwrap().unwrap();
    p.open("/api/setup", json!({ "code": code, "password": "another made-up password" })).await;
    assert_eq!(p.balance(&id).await, 5_000_000);
}

#[tokio::test]
async fn rejects_writes_from_another_site() {
    let p = TestApp::logged_in().await;
    let mut s = http_request("DELETE", "/api/session", &p.cookie, &Value::Null);
    s.headers_mut().insert(header::ORIGIN, "https://other.test".parse().unwrap());
    assert_eq!(p.app.clone().oneshot(s).await.unwrap().status(), StatusCode::FORBIDDEN);
    p.ok("GET", "/api/accounts", Value::Null).await;
}

#[tokio::test]
async fn balances_come_from_transactions() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 100_000_000).await;
    let b = p.account("South Wallet", "COP", 0).await;
    p.ok("POST", "/api/transactions", tx("expense", &a, 2_500_000, "2027-03-10")).await;
    p.ok("POST", "/api/transactions", tx("income", &a, 1_000_000, "2027-03-11")).await;
    let t = with(
        tx("transfer", &a, 50_000_000, "2027-03-12"),
        json!({ "to_account_id": b, "charges_gmf": true }),
    );
    let v = p.ok("POST", "/api/transactions", t).await;
    assert_eq!(v["entries"].as_array().unwrap().len(), 3);
    // 4x1000 of $500,000 = $2,000.
    assert_eq!(p.balance(&a).await, 100_000_000 - 2_500_000 + 1_000_000 - 50_000_000 - 200_000);
    assert_eq!(p.balance(&b).await, 50_000_000);
    // A future one does not change today's balance yet.
    p.ok("POST", "/api/transactions", tx("expense", &b, 100, "2027-03-16")).await;
    assert_eq!(p.balance(&b).await, 50_000_000);
}

#[tokio::test]
async fn repeating_a_request_does_not_duplicate() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    let g = tx("expense", &a, 1_000, "2027-03-10");
    let one = p.ok("POST", "/api/transactions", g.clone()).await;
    assert_eq!(p.ok("POST", "/api/transactions", g.clone()).await, one);
    assert_eq!(p.balance(&a).await, -1_000);
    let other = with(g.clone(), json!({ "amount": 2_000 }));
    assert_eq!(p.request("POST", "/api/transactions", other).await.0, StatusCode::CONFLICT);
    // Once deleted, the repeated request does not revive it.
    let g_id = g["id"].clone();
    let path = format!("/api/transactions/{}?version=1", g["id"].as_str().unwrap());
    p.ok("DELETE", &path, Value::Null).await;
    assert_eq!(p.request("POST", "/api/transactions", g).await.0, StatusCode::NOT_FOUND);
    assert_eq!(p.balance(&a).await, 0);
    // Undoing brings it back only once.
    let ids = json!({ "ids": [g_id] });
    let r = p.ok("POST", "/api/transactions/restore", ids.clone()).await;
    assert_eq!(r["applied"], 1);
    let r = p.ok("POST", "/api/transactions/restore", ids).await;
    assert_eq!(r["applied"], 0);
    assert_eq!(p.balance(&a).await, -1_000);
}

#[tokio::test]
async fn an_old_edit_does_not_overwrite_the_new_one() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    let g = tx("expense", &a, 1_000, "2027-03-10");
    p.ok("POST", "/api/transactions", g.clone()).await;
    let path = format!("/api/transactions/{}", g["id"].as_str().unwrap());
    let v = p.ok("PUT", &path, with(g.clone(), json!({ "version": 1, "amount": 3_000 }))).await;
    assert_eq!(v["version"], 2);
    let old = with(g, json!({ "version": 1, "amount": 9_000 }));
    assert_eq!(p.request("PUT", &path, old).await.0, StatusCode::CONFLICT);
    assert_eq!(p.balance(&a).await, -3_000);
}

#[tokio::test]
async fn the_opening_balance_can_be_corrected_but_not_converted() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 10_000).await;
    let opening = with(tx("opening", &a, 12_000, "2027-01-01"), json!({ "id": a, "version": 1 }));
    let path = format!("/api/transactions/{a}");
    p.ok("PUT", &path, opening.clone()).await;
    assert_eq!(p.balance(&a).await, 12_000);
    let expense = with(opening, json!({ "kind": "expense", "version": 2 }));
    assert_eq!(p.request("PUT", &path, expense).await.0, StatusCode::UNPROCESSABLE_ENTITY);
    let r = p.ok("DELETE", &format!("{path}?version=2"), Value::Null).await;
    assert_eq!(r, json!({ "applied": 0, "skipped": 1 }));
    let loose = tx("opening", &a, 1, "2027-01-01");
    assert_eq!(
        p.request("POST", "/api/transactions", loose).await.0,
        StatusCode::UNPROCESSABLE_ENTITY
    );
}

#[tokio::test]
async fn a_batch_applies_all_or_nothing() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    let (g, i) = (tx("expense", &a, 1_000, "2027-03-10"), tx("income", &a, 500, "2027-03-10"));
    p.ok("POST", "/api/transactions", g.clone()).await;
    p.ok("POST", "/api/transactions", i.clone()).await;
    let batch = |va: i64, vb: i64, change: Value| {
        json!({ "transactions": [{ "id": g["id"], "version": va }, { "id": i["id"], "version": vb }],
            "change": change })
    };
    let r = batch(1, 1, json!({ "action": "categorize", "category_id": "mercado" }));
    let r = p.ok("POST", "/api/transactions/batch", r).await;
    assert_eq!(r, json!({ "applied": 1, "skipped": 1 }));
    // The second version does not match: the first one is not deleted either.
    let r = batch(2, 7, json!({ "action": "delete" }));
    assert_eq!(p.request("POST", "/api/transactions/batch", r).await.0, StatusCode::CONFLICT);
    assert_eq!(p.balance(&a).await, -500);
}

#[tokio::test]
async fn filters_and_paginates_without_losing_or_repeating() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    for d in 1..=7 {
        let m = with(
            tx("expense", &a, d * 100, "2027-03-05"),
            json!({ "description": format!("Café {d}"), "category_id": "comida", "tags": ["Trip"] }),
        );
        p.ok("POST", "/api/transactions", m).await;
    }
    p.ok("POST", "/api/transactions", tx("expense", &a, 50, "2027-03-06")).await;
    let (mut seen, mut limit) = (vec![], String::new());
    loop {
        let v = p.ok("GET", &format!("/api/transactions?limit=3{limit}"), Value::Null).await;
        seen.extend(v["transactions"].as_array().unwrap().iter().map(|m| m["id"].to_string()));
        let Some(s) = v["next"].as_str() else { break };
        limit = format!("&before={}", s.replace('|', "%7C"));
    }
    assert_eq!(seen.len(), 9);
    seen.sort();
    seen.dedup();
    assert_eq!(seen.len(), 9);
    for (filter, n) in [
        ("text=CAFE", 7),
        ("text=%25", 0),
        ("category_id=cotidianos", 7),
        ("category_id=none", 1),
        ("tag=trip", 7),
        ("from=2027-03-06", 1),
        ("kind=income", 0),
    ] {
        let v = p.ok("GET", &format!("/api/transactions?{filter}"), Value::Null).await;
        assert_eq!(v["transactions"].as_array().unwrap().len(), n, "{filter}");
    }
}

#[tokio::test]
async fn pages_by_day_then_registration_time_even_when_ids_run_backwards() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    let first = "ffffffff-0000-4000-8000-000000000001";
    let second = "00000000-0000-4000-8000-000000000002";
    let tied = "00000000-0000-4000-8000-000000000003";
    let yesterday = "ffffffff-0000-4000-8000-000000000004";
    for (id, date, elapsed) in [
        (first, "2027-03-05", 0),
        (second, "2027-03-05", 60),
        (tied, "2027-03-05", 0),
        (yesterday, "2027-03-04", 60),
    ] {
        p.clock.fetch_add(elapsed, Ordering::Relaxed);
        let m = with(tx("expense", &a, 500, date), json!({ "id": id }));
        p.ok("POST", "/api/transactions", m).await;
    }

    let path = "/api/transactions?kind=expense&limit=1";
    let mut page = p.ok("GET", path, Value::Null).await;
    for expected in [tied, second, first, yesterday] {
        assert_eq!(page["transactions"][0]["id"], expected);
        if expected != yesterday {
            let cursor = page["next"].as_str().unwrap().replace('|', "%7C");
            page = p.ok("GET", &format!("{path}&before={cursor}"), Value::Null).await;
        }
    }
    assert!(page["next"].is_null());
}

#[tokio::test]
async fn the_summary_ignores_transfers_and_adjustments() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    let b = p.account("South Wallet", "COP", 0).await;
    let g = with(tx("expense", &a, 30_000, "2027-03-02"), json!({ "category_id": "mercado" }));
    p.ok("POST", "/api/transactions", g).await;
    p.ok("POST", "/api/transactions", tx("expense", &a, 10_000, "2027-02-10")).await;
    p.ok("POST", "/api/transactions", tx("expense", &a, 99_000, "2027-02-20")).await;
    p.ok("POST", "/api/transactions", tx("income", &a, 80_000, "2027-03-01")).await;
    p.ok("POST", "/api/transactions", tx("adjustment", &a, -7_000, "2027-03-03")).await;
    let t = with(
        tx("transfer", &a, 1_000_000, "2027-03-04"),
        json!({ "to_account_id": b, "charges_gmf": true }),
    );
    p.ok("POST", "/api/transactions", t).await;
    let v = p.ok("GET", "/api/summary", Value::Null).await;
    assert_eq!(v["period"], json!({ "from": "2027-03-01", "to": "2027-03-15" }));
    let m = &v["currencies"][0];
    assert_eq!(m["income"], 80_000);
    assert_eq!(m["expenses"], 34_000);
    assert_eq!(m["previous_expenses"], 10_000);
    assert_eq!(
        m["categories"],
        json!([
            { "category_id": "mercado", "total": 30_000, "previous": 0 },
            { "category_id": "gmf", "total": 4_000, "previous": 0 },
            // Nothing this month: it is only there to compare.
            { "category_id": null, "total": 0, "previous": 10_000 }
        ])
    );
}

#[tokio::test]
async fn converts_dollars_with_the_pesos_i_state() {
    let p = TestApp::logged_in().await;
    let usd = p.account("Dólares", "USD", 10_000).await;
    let cop = p.account("North Bank", "COP", 0).await;
    let base = with(tx("transfer", &usd, 5_000, "2027-03-01"), json!({ "to_account_id": cop }));
    let r = p.request("POST", "/api/transactions", base.clone()).await;
    assert_eq!(r.0, StatusCode::UNPROCESSABLE_ENTITY);
    p.ok("POST", "/api/transactions", with(base, json!({ "to_amount": 20_123_456 }))).await;
    assert_eq!((p.balance(&usd).await, p.balance(&cop).await), (5_000, 20_123_456));
}

#[tokio::test]
async fn suggests_the_most_used() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    let b = p.account("South Wallet", "COP", 0).await;
    for (account, category, desc) in
        [(&b, "comida", "Store"), (&b, "comida", "store"), (&a, "transporte", "Bus")]
    {
        let m = with(
            tx("expense", account, 100, "2027-03-01"),
            json!({ "category_id": category, "description": desc }),
        );
        p.ok("POST", "/api/transactions", m).await;
    }
    let v = p.ok("GET", "/api/suggestions", Value::Null).await;
    assert_eq!(v["account_id"], b);
    assert_eq!(v["categories"], json!(["comida", "transporte"]));
    assert_eq!(v["descriptions"].as_array().unwrap().len(), 2);
}

#[tokio::test]
async fn an_account_with_a_balance_cannot_be_archived() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 100).await;
    let ed = |version: i64| {
        json!({ "version": version, "name": "North Bank", "kind": "bank", "charges_gmf": false,
            "archived": true })
    };
    let path = format!("/api/accounts/{a}");
    assert_eq!(p.request("PUT", &path, ed(1)).await.0, StatusCode::UNPROCESSABLE_ENTITY);
    p.ok("POST", "/api/transactions", tx("expense", &a, 100, "2027-03-01")).await;
    p.ok("PUT", &path, ed(1)).await;
    let r = p.request("POST", "/api/transactions", tx("expense", &a, 1, "2027-03-01")).await;
    assert_eq!(r.0, StatusCode::UNPROCESSABLE_ENTITY);
}

#[tokio::test]
async fn limits_what_the_browser_may_use_and_insists_on_https_only_behind_it() {
    let mut p = TestApp::new().await;
    let health =
        || axum::http::Request::get("/api/health").body(axum::body::Body::empty()).unwrap();
    let plain = p.app.clone().oneshot(health()).await.unwrap();
    assert_eq!(
        plain.headers()["permissions-policy"],
        "camera=(), geolocation=(), microphone=(self), payment=(), usb=()"
    );
    assert!(!plain.headers().contains_key(header::STRICT_TRANSPORT_SECURITY));
    p.behind_https().await;
    let secure = p.app.clone().oneshot(health()).await.unwrap();
    assert_eq!(secure.headers()[header::STRICT_TRANSPORT_SECURITY], "max-age=31536000");
}

#[tokio::test]
async fn accents_come_back_as_they_were_written() {
    let p = TestApp::logged_in().await;
    let spanish = "Dinámico áéíóú ÁÉÍÓÚ ñÑ üÜ ¿¡";
    let account = p.account(spanish, "COP", 10_000).await;
    let v = p.ok("GET", "/api/accounts", Value::Null).await;
    assert_eq!(v[0]["name"], spanish);
    let t = with(
        tx("expense", &account, 1_000, "2027-03-10"),
        json!({ "description": spanish, "note": spanish }),
    );
    p.ok("POST", "/api/transactions", t).await;
    let v = p.ok("GET", "/api/transactions?text=dinamico", Value::Null).await;
    let found = &v["transactions"][0];
    assert_eq!((&found["description"], &found["note"]), (&json!(spanish), &json!(spanish)));

    // In another encoding it is refused: never kept with its accents broken.
    let body = json!({ "id": uuid::Uuid::now_v7(), "name": "Din#mico", "kind": "bank",
        "currency": "COP", "charges_gmf": false, "opening_balance": 0, "opening_date": "2027-01-01" });
    let mut bytes = body.to_string().into_bytes();
    let at = bytes.iter().position(|b| *b == b'#').unwrap();
    bytes[at] = 0xe1;
    let mut r = http_request("POST", "/api/accounts", &p.cookie, &Value::Null);
    *r.body_mut() = axum::body::Body::from(bytes);
    let r = p.app.clone().oneshot(r).await.unwrap();
    assert_eq!(r.status(), StatusCode::UNPROCESSABLE_ENTITY);
}
