//! The assistant with a model of this network: without a key, without a cost.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::{Json, Router, body::Body, extract::State, http::HeaderMap, http::StatusCode};
use common::{TestApp, http_request, with};
use serde_json::{Value, json};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tower::ServiceExt;
use uuid::Uuid;

type Seen = Arc<Mutex<Vec<HeaderMap>>>;

/// Always says the same. Answers its address and the headers it was asked with.
async fn model() -> (String, Seen) {
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    let seen = Seen::default();
    let answer = |State(seen): State<Seen>, headers: HeaderMap| async move {
        seen.lock().unwrap().push(headers);
        Json(json!({ "choices": [{ "message": { "role": "assistant", "content": "Hola" } }],
            "usage": { "prompt_tokens": 1000, "completion_tokens": 100 } }))
    };
    let app = Router::new().fallback(answer).with_state(seen.clone());
    tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
    (url, seen)
}

fn settings(url: &str, model: &str) -> Value {
    json!({ "provider": "compatible", "url": url, "model": model, "reads_images": false,
        "price": { "input": 0, "cached": 0, "output": 0 }, "voice": null,
        "monthly_limit": 0, "keep_days": null, "accepted": true })
}

/// Sends a message and waits for its answer.
async fn say(p: &TestApp, text: &str, patience: Duration) -> Value {
    let conversation = Uuid::now_v7().to_string();
    let body = format!(
        "--b\r\nContent-Disposition: form-data; name=\"id\"\r\n\r\n{}\r\n\
         --b\r\nContent-Disposition: form-data; name=\"text\"\r\n\r\n{text}\r\n--b--\r\n",
        Uuid::now_v7()
    );
    let path = format!("/api/conversations/{conversation}/messages");
    let mut r = http_request("POST", &path, &p.cookie, &Value::Null).map(|_| Body::from(body));
    r.headers_mut().insert("content-type", "multipart/form-data; boundary=b".parse().unwrap());
    assert_eq!(p.app.clone().oneshot(r).await.unwrap().status(), StatusCode::OK);
    let until = tokio::time::Instant::now() + patience;
    loop {
        let v = p.ok("GET", &format!("/api/conversations/{conversation}"), Value::Null).await;
        if v["messages"].as_array().unwrap().iter().all(|m| m["status"] != "pending") {
            return v["messages"].clone();
        }
        assert!(tokio::time::Instant::now() < until, "the model never finished");
        tokio::time::sleep(Duration::from_millis(20)).await;
    }
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn a_model_of_the_network_needs_no_key_and_no_restart() {
    let mut p = TestApp::logged_in().await;
    let (url, seen) = model().await;
    let (_, v) = p.request("PUT", "/api/assistant", settings(&url, "small")).await;
    assert_eq!(v["code"], "provider_not_allowed");

    // Only the administrator adds it, and only from the network.
    let (guest, _) = p.guest("Alex").await;
    let add = |urls: Value| json!({ "urls": urls });
    for (method, body) in [("GET", Value::Null), ("PUT", add(json!([url])))] {
        let s = http_request(method, "/api/assistant/services", &guest, &body);
        assert_eq!(p.app.clone().oneshot(s).await.unwrap().status(), StatusCode::FORBIDDEN);
    }
    let out = add(json!(["https://example.com/v1"]));
    assert_eq!(
        p.request("PUT", "/api/assistant/services", out).await.1["code"],
        "service_not_local"
    );
    let v = p.ok("PUT", "/api/assistant/services", add(json!([url]))).await;
    let own = format!("{url}/v1");
    assert_eq!(v["urls"], json!([own]));

    let v = p.ok("PUT", "/api/assistant", settings(&own, "small")).await;
    assert_eq!(
        (&v["ready"], &v["stopped"], &v["local"]),
        (&json!(true), &json!(false), &json!([own]))
    );
    let said = say(&p, "Hola", Duration::from_secs(10)).await;
    assert_eq!(said[1]["text"], "Hola");
    assert!(seen.lock().unwrap().iter().all(|h| !h.contains_key("authorization")));
    assert_eq!(p.ok("GET", "/api/assistant", Value::Null).await["spent"], 0);

    // If the model has a key, the one that listens somewhere else does not receive it.
    let (ears, heard) = model().await;
    let both = add(json!([url, ears]));
    p.ok("PUT", "/api/assistant/services", both).await;
    let voice = json!({ "url": format!("{ears}/v1"), "model": "listener", "price": 0 });
    let v = with(settings(&own, "small"), json!({ "key": "made-up", "voice": voice }));
    assert_eq!(p.ok("PUT", "/api/assistant", v).await["listens"], true);
    say(&p, "Hola", Duration::from_secs(10)).await;
    assert_eq!(seen.lock().unwrap().last().unwrap()["authorization"], "Bearer made-up");
    assert!(heard.lock().unwrap().is_empty());

    // It is still there after a restart, and stops being used as soon as it is removed.
    p.restart().await;
    say(&p, "Hola", Duration::from_secs(10)).await;
    p.ok("PUT", "/api/assistant/services", add(json!([]))).await;
    let v = p.ok("GET", "/api/assistant/services", Value::Null).await;
    assert_eq!(v["urls"], json!([]));
    let (_, v) = p.request("PUT", "/api/assistant", settings(&own, "small")).await;
    assert_eq!(v["code"], "provider_not_allowed");
}

/// With `KEEL_TEST_MODEL="http://127.0.0.1:11434/v1 name-of-the-model"`.
#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
#[ignore = "asks a real model that is running in this network"]
async fn a_real_model_proposes_a_transaction() {
    let given = std::env::var("KEEL_TEST_MODEL").unwrap();
    let (url, name) = given.split_once(' ').unwrap();
    let p = TestApp::logged_in().await;
    p.account("Efectivo", "COP", 500_000_00).await;
    let v = p.ok("PUT", "/api/assistant/services", json!({ "urls": [url] })).await;
    p.ok("PUT", "/api/assistant", settings(v["urls"][0].as_str().unwrap(), name)).await;
    let text = "Registra un gasto de 25000 pesos en almuerzo, pagado en efectivo hoy.";
    let said = say(&p, text, Duration::from_secs(900)).await;
    let proposal = &said[1]["proposals"][0];
    assert_eq!(proposal["status"], "open", "{said}");
    assert_eq!(proposal["data"]["amount"], 25_000_00, "{said}");
}
