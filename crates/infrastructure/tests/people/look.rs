//! How each person wants Keel to look, on several devices.

#![allow(clippy::unwrap_used)]

use crate::common;

use axum::http::StatusCode;
use common::*;
use serde_json::{Value, json};
use std::sync::atomic::Ordering;

fn change(key: &str, value: Value, ago: i64) -> Value {
    json!({ "changes": [{ "key": key, "value": value, "ago": ago }] })
}

fn neon(name: &str) -> Value {
    json!({ "theme": "keel", "name": name, "accent": "#39ff14", "paper": "sand" })
}

#[tokio::test]
async fn the_most_recent_change_of_each_piece_stays() {
    let mut p = TestApp::logged_in().await;
    let look = "/api/look";
    assert_eq!(p.ok("GET", look, Value::Null).await, json!({ "pieces": {} }));

    p.ok("PUT", look, change("active", json!({ "theme": "keel" }), 0)).await;
    let v = p
        .ok("PUT", look, change("keel", json!({ "theme": "keel", "accent": "blue" }), 60_000))
        .await;
    assert_eq!(v["pieces"]["active"], json!({ "theme": "keel" }));
    assert_eq!(v["pieces"]["keel"]["accent"], "blue");

    // Changed before on a phone that had no connection until now: it does not win.
    let older = json!({ "theme": "keel", "accent": "plum" });
    let v = p.ok("PUT", look, change("keel", older.clone(), 61_000)).await;
    assert_eq!(v["pieces"]["keel"]["accent"], "blue");
    let v = p.ok("PUT", look, change("keel", older, 59_000)).await;
    assert_eq!(v["pieces"]["keel"]["accent"], "plum");

    // A clock that goes ahead does not win over what comes later.
    p.ok("PUT", look, change("keel", json!({ "theme": "keel", "accent": "teal" }), -9_000_000))
        .await;
    p.clock.fetch_add(1, Ordering::Relaxed);
    let v = p.ok("PUT", look, change("keel", json!({ "theme": "keel" }), 0)).await;
    assert_eq!(v["pieces"]["keel"], json!({ "theme": "keel" }));

    // It is kept with the finances of the person, also after a restart.
    p.restart().await;
    assert_eq!(p.ok("GET", look, Value::Null).await, v);
}

#[tokio::test]
async fn what_was_removed_does_not_come_back() {
    let p = TestApp::logged_in().await;
    let look = "/api/look";
    p.ok("PUT", look, change("one", neon("Mine"), 0)).await;
    p.ok("PUT", look, change("two", neon("Another"), 0)).await;
    p.clock.fetch_add(10, Ordering::Relaxed);
    let v = p.ok("PUT", look, change("one", Value::Null, 0)).await;
    assert_eq!(v, json!({ "pieces": { "two": neon("Another") } }));
    // Edited before, on a device that did not know.
    let v = p.ok("PUT", look, change("one", neon("Late"), 5_000)).await;
    assert_eq!(v["pieces"]["one"], Value::Null);
    let v = p.ok("PUT", look, change("one", neon("Back"), 0)).await;
    assert_eq!(v["pieces"]["one"]["name"], "Back");
}

#[tokio::test]
async fn each_person_has_their_own() {
    let mut p = TestApp::logged_in().await;
    let (guest, _) = p.guest("Guest").await;
    p.ok("PUT", "/api/look", change("active", json!({ "theme": "keel" }), 0)).await;
    p.cookie = guest;
    assert_eq!(p.ok("GET", "/api/look", Value::Null).await, json!({ "pieces": {} }));
}

#[tokio::test]
async fn rejects_what_is_not_a_look() {
    let p = TestApp::logged_in().await;
    let long = "n".repeat(41);
    for (key, value) in [
        ("", json!({ "theme": "keel" })),
        ("With Space", json!({ "theme": "keel" })),
        ("one", json!({ "theme": "" })),
        ("one", json!({ "theme": "keel", "accent": "#FF0000" })),
        ("one", json!({ "theme": "keel", "accent": "#ff00" })),
        ("one", json!({ "theme": "keel", "paper": "url(x)" })),
        ("one", json!({ "theme": "keel", "chart": "" })),
        ("one", json!({ "theme": "keel", "name": "  " })),
        ("one", json!({ "theme": "keel", "name": long })),
        ("one", json!({ "accent": "blue" })),
    ] {
        let (status, _) = p.request("PUT", "/api/look", change(key, value.clone(), 0)).await;
        assert_eq!(status, StatusCode::UNPROCESSABLE_ENTITY, "{key} {value}");
    }
    let many: Vec<Value> =
        (0..101).map(|i| json!({ "key": format!("k{i}"), "value": neon("N"), "ago": 0 })).collect();
    for part in [&many[..], &many[..60], &many[60..]] {
        let (status, _) = p.request("PUT", "/api/look", json!({ "changes": part })).await;
        let fits = part.len() == 60;
        assert_eq!(status == StatusCode::OK, fits, "{}", part.len());
    }
    let v = p.ok("GET", "/api/look", Value::Null).await;
    assert_eq!(v["pieces"].as_object().unwrap().len(), 60);
}
