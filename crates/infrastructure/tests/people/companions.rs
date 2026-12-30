//! The companions that each person brings: a card and a picture, only for them.

#![allow(clippy::unwrap_used)]

use crate::common;

use axum::http::StatusCode;
use base64::{Engine, engine::general_purpose::STANDARD};
use common::{TestApp, bank, plum};
use keel_infrastructure::plugins::check;
use serde_json::{Value, json};

const ALL: &str = "/api/companions";
const PREVIEW: &str = "/api/companions/preview";

async fn list(p: &TestApp) -> Value {
    p.ok("GET", ALL, Value::Null).await
}

#[tokio::test]
async fn it_is_seen_before_adding_it() {
    let p = TestApp::logged_in().await;
    let (status, v) = p.upload(PREVIEW, plum::demo(json!({}))).await;
    assert_eq!((status, &v["replaces"]), (StatusCode::OK, &Value::Null));
    let c = &v["companion"];
    assert_eq!((&c["id"], &c["name"]), (&json!("own-plum"), &json!("Plum")));
    assert_eq!(c["frames"], json!(["walk0", "walk1", "sit0", "sleep0"]));
    assert_eq!((&c["pace"], &c["gives"]), (&json!("runs"), &json!("fire")));
    // Walking, sitting and asleep, and the rest from those.
    let cells = json!([0, 1, 0, 1, 0, 1, 2, 2, 2, 2, 2, 3, 3, 1, 1, 1, 2, 2, 0]);
    assert_eq!(c["cells"], cells);
    assert_eq!(STANDARD.decode(c["picture"].as_str().unwrap()).unwrap(), plum::PICTURE);
    assert_eq!(list(&p).await, json!([]));

    let (_, added) = p.upload(ALL, plum::demo(json!({}))).await;
    assert_eq!(added, *c);
    assert_eq!(list(&p).await, json!([added]));

    // A new version takes its place.
    let newer = plum::demo(json!({ "version": "1.1.0", "name": "Prune" }));
    assert_eq!(p.upload(PREVIEW, newer.clone()).await.1["replaces"], "1.0.0");
    p.upload(ALL, newer).await;
    let v = list(&p).await;
    assert_eq!((v.as_array().unwrap().len(), &v[0]["name"]), (1, &json!("Prune")));

    p.ok("DELETE", "/api/companions/own-plum", Value::Null).await;
    assert_eq!(list(&p).await, json!([]));
    let (status, v) = p.request("DELETE", "/api/companions/own-plum", Value::Null).await;
    assert_eq!((status, &v["code"]), (StatusCode::NOT_FOUND, &json!("companion_not_found")));
}

#[tokio::test]
async fn each_person_has_theirs() {
    let mut p = TestApp::logged_in().await;
    p.upload(ALL, plum::demo(json!({}))).await;
    let guest = p.guest("Bob").await.0;
    let admin = std::mem::replace(&mut p.cookie, guest);
    assert_eq!(list(&p).await, json!([]));
    // They need nobody's permission for their own.
    assert_eq!(p.upload(ALL, plum::demo(json!({ "name": "Bob's" }))).await.0, StatusCode::OK);
    p.cookie = admin;
    assert_eq!(list(&p).await[0]["name"], "Plum");
}

#[tokio::test]
async fn it_stays_when_starting_over() {
    let p = TestApp::logged_in().await;
    p.upload(ALL, plum::demo(json!({}))).await;
    p.ok("POST", "/api/start-over", Value::Null).await;
    assert_eq!(list(&p).await[0]["id"], "own-plum");
}

#[tokio::test]
async fn what_cannot_be_added_says_why() {
    let p = TestApp::logged_in().await;
    let four = json!({ "says": ["Hey"], "frames": ["walk0", "walk1", "sit0", "sleep0", "run0"] });
    for (file, code) in [
        (b"not a zip".to_vec(), "plugin_damaged"),
        (bank::demo(json!({})), "companion_expected"),
        (plum::demo(json!({ "format": 4 })), "plugin_needs_update"),
        (plum::demo(json!({ "format": 2 })), "plugin_damaged"),
        (plum::demo(json!({ "platforms": [{ "code": "a", "name": "A" }] })), "plugin_damaged"),
        // Its picture does not have the five it says.
        (plum::demo(json!({ "companion": four })), "plugin_damaged"),
        (plum::drawn(json!({}), b"<svg/>"), "plugin_damaged"),
        (plum::drawn(json!({}), &vec![0; 200 * 1024]), "plugin_damaged"),
    ] {
        for path in [ALL, PREVIEW] {
            assert_eq!(p.upload(path, file.clone()).await.1["code"], code);
        }
    }
    // Where files are read it does not say what it is: whoever opens it may not know that there are.
    for path in ["/api/plugins/file", "/api/plugins/file/preview"] {
        let (_, v) = p.upload(path, plum::demo(json!({}))).await;
        assert_eq!(v["code"], "plugin_reads_nothing");
    }
    for n in 0..12 {
        let one = plum::demo(json!({ "id": format!("plum-{n}") }));
        assert_eq!(p.upload(ALL, one).await.0, StatusCode::OK);
    }
    let (_, v) = p.upload(ALL, plum::demo(json!({}))).await;
    assert_eq!(v, json!({ "code": "too_many_companions", "max": 12 }));
}

#[test]
fn whoever_makes_one_sees_what_is_missing() {
    let dir = tempfile::tempdir().unwrap();
    let file = dir.path().join("plum.keel");
    std::fs::write(&file, plum::demo(json!({}))).unwrap();
    let said = check::run(&file, None).unwrap();
    assert!(said.contains("Grrr / Fire!") && said.contains("walk0   its own"), "{said}");
    assert!(said.contains("happy   as sit0"), "{said}");
    std::fs::write(&file, plum::drawn(json!({}), b"GIF89a")).unwrap();
    assert!(check::run(&file, None).unwrap_err().contains("companion.png: it is not a PNG"));
}
