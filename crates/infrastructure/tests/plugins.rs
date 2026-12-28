//! Plugins from the API: who can install them, from where, and what is left when they go.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

mod common;

use axum::http::StatusCode;
use axum::{Router, routing::get};
use common::{TestApp, bank, broker};
use keel_infrastructure::plugins::{check, package};
use serde_json::{Value, json};

const FILE: &str = "/api/plugins/file";

/// So that nobody edits one and forgets the other.
#[test]
fn the_code_of_the_tests_is_the_one_that_is_read() {
    let compiled = wat::parse_str(include_str!("plugin/plugin.wat")).unwrap();
    assert!(compiled == bank::CODE, "compile plugin.wat again into plugin.wasm");
    let compiled = wat::parse_str(include_str!("plugin/investment.wat")).unwrap();
    assert!(compiled == broker::CODE, "compile investment.wat again into investment.wasm");
}

fn statement() -> Value {
    json!({ "product": "demo", "from": "2027-01-01", "to": "2027-01-31", "opening_balance": 0,
        "account": { "final_balance": 5_000_00,
            "rows": [bank::row("2027-01-13", "Received", 4_000_00)] } })
}

async fn read(p: &TestApp) -> Value {
    let files = json!([bank::file("a.pdf", &statement())]);
    p.ok("POST", "/api/imports/statements", files).await
}

async fn list(p: &TestApp) -> Value {
    p.ok("GET", "/api/plugins", Value::Null).await
}

#[tokio::test]
async fn a_plugin_from_a_file_is_seen_before_installing_it() {
    let p = TestApp::logged_in().await;
    assert_eq!(read(&p).await["unread"], json!(["a.pdf"]));
    let (_, v) = p.upload("/api/plugins/file/preview", bank::demo(json!({}))).await;
    assert_eq!((&v["plugin"]["name"], &v["replaces"]), (&json!("Demo"), &Value::Null));
    assert_eq!(list(&p).await["installed"], json!([]));

    let (status, v) = p.upload(FILE, bank::demo(json!({}))).await;
    assert_eq!((status, &v["source"]), (StatusCode::OK, &json!("file")));
    let v = read(&p).await;
    assert_eq!(v["unread"], json!([]));
    let read = &v["products"][0];
    assert_eq!((&read["name"], &read["currency"]), (&json!("Demo"), &json!("COP")));
    // Whether it adds up is calculated by Keel.
    assert_eq!(read["statements"][0]["unexplained"], 1_000_00);

    let newer = bank::demo(json!({ "version": "1.1.0" }));
    let (_, v) = p.upload("/api/plugins/file/preview", newer).await;
    assert_eq!(v["replaces"], "1.0.0");
}

#[tokio::test]
async fn what_was_imported_stays_when_its_plugin_goes() {
    let p = TestApp::with_bank().await;
    let account = p.account("Demo", "COP", 0).await;
    let v = read(&p).await;
    let s = &v["products"][0]["statements"][0];
    assert_eq!(v["products"][0]["account_id"], json!(account));
    let reading = json!({ "file": "a.pdf", "readings": [{ "account_id": account,
        "product": "demo", "rows": s["rows"], "cutoffs": [] }] });
    p.ok("POST", "/api/imports/reading", reading).await;
    assert_eq!(list(&p).await["missing"], json!(false));

    p.ok("DELETE", "/api/plugins/installed/demo", Value::Null).await;
    assert_eq!(p.balance(&account).await, 4_000_00);
    assert_eq!(list(&p).await, json!({ "installed": [], "missing": true }));
    let (status, v) = p.request("DELETE", "/api/plugins/installed/demo", Value::Null).await;
    assert_eq!((status, &v["code"]), (StatusCode::NOT_FOUND, &json!("plugin_not_found")));

    // It comes back knowing which account it was.
    p.upload(FILE, bank::demo(json!({}))).await;
    assert_eq!(read(&p).await["products"][0]["account_id"], json!(account));
}

#[tokio::test]
async fn only_the_administrator_changes_them() {
    let mut p = TestApp::with_bank().await;
    p.cookie = p.guest("Bob").await.0;
    // It reads the statements of everyone, and everyone sees which there are.
    assert_eq!(list(&p).await["installed"][0]["name"], "Demo");
    assert_eq!(read(&p).await["products"][0]["product"], "demo");
    for (method, path) in [
        ("GET", "/api/plugins/official"),
        ("POST", "/api/plugins/official/demo"),
        ("POST", "/api/plugins/file/preview"),
        ("POST", "/api/plugins/file"),
        ("DELETE", "/api/plugins/installed/demo"),
    ] {
        let (status, v) = p.request(method, path, Value::Null).await;
        assert_eq!((status, &v["code"]), (StatusCode::FORBIDDEN, &json!("admin_only")), "{path}");
    }
}

#[tokio::test]
async fn what_cannot_be_installed_says_why() {
    let p = TestApp::with_bank().await;
    let network = wat::parse_str(r#"(module (import "env" "fetch" (func)))"#).unwrap();
    for (file, code) in [
        (b"not a zip".to_vec(), "plugin_damaged"),
        (bank::pack("{}", bank::CODE), "plugin_damaged"),
        (bank::demo(json!({ "id": "../demo" })), "plugin_damaged"),
        (bank::demo(json!({ "format": 3, "products": "of another shape" })), "plugin_needs_update"),
        (bank::pack(bank::MANIFEST, b"not wasm"), "plugin_damaged"),
        (bank::pack(bank::MANIFEST, &network), "plugin_asks_for_more"),
        // Another one with the products of the first.
        (bank::demo(json!({ "id": "copy" })), "plugin_product_taken"),
    ] {
        for path in [FILE, "/api/plugins/file/preview"] {
            assert_eq!(p.upload(path, file.clone()).await.1["code"], code);
        }
    }
    assert_eq!(list(&p).await["installed"].as_array().unwrap().len(), 1);
}

/// An official list with one plugin, and the same one with something changed after reviewing it.
async fn official(version: &str) -> String {
    let file = bank::demo(json!({ "version": version }));
    let entry = |id: &str| {
        let mut e: Value = serde_json::from_str(bank::MANIFEST).unwrap();
        let name = format!("{id}-{version}.keel");
        let fields = json!({ "id": id, "version": version, "file": name });
        e.as_object_mut().unwrap().extend(fields.as_object().unwrap().clone());
        e["sha256"] = json!(package::fingerprint(&file));
        e
    };
    let list = json!({ "plugins": [entry("demo"), entry("changed")] }).to_string();
    let changed = [file.as_slice(), b"x"].concat();
    let app = Router::new()
        .route("/index.json", get(|| async move { list }))
        .route(&format!("/demo-{version}.keel"), get(|| async move { file }))
        .route(&format!("/changed-{version}.keel"), get(|| async move { changed }));
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
    url
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn the_official_list_installs_only_what_was_reviewed() {
    let mut p = TestApp::logged_in().await;
    let v = p.request("GET", "/api/plugins/official", Value::Null).await.1;
    assert_eq!(v["code"], "plugin_list_unavailable");
    p.plugins_from(&official("1.0.0").await).await;
    let offers = p.ok("GET", "/api/plugins/official", Value::Null).await;
    assert_eq!((&offers[0]["installed"], &offers[0]["used"]), (&Value::Null, &json!(false)));

    let v = p.request("POST", "/api/plugins/official/changed", Value::Null).await.1;
    assert_eq!(v["code"], "plugin_changed");
    let v = p.request("POST", "/api/plugins/official/other", Value::Null).await.1;
    assert_eq!(v["code"], "plugin_not_found");
    let v = p.ok("POST", "/api/plugins/official/demo", Value::Null).await;
    assert_eq!(v["source"], "official");

    // A new version is offered, and nothing changes until someone says so.
    p.plugins_from(&official("1.1.0").await).await;
    let offers = p.ok("GET", "/api/plugins/official", Value::Null).await;
    let demo = offers.as_array().unwrap().iter().find(|o| o["id"] == "demo").unwrap();
    assert_eq!((&demo["installed"], &demo["update"]), (&json!("1.0.0"), &json!(true)));
    assert_eq!(list(&p).await["installed"][0]["version"], "1.0.0");
    p.ok("POST", "/api/plugins/official/demo", Value::Null).await;
    assert_eq!(list(&p).await["installed"][0]["version"], "1.1.0");
}

#[test]
fn whoever_makes_one_sees_what_it_reads() {
    let dir = tempfile::tempdir().unwrap();
    let (plugin, example) = (dir.path().join("demo.keel"), dir.path().join("statement.txt"));
    std::fs::write(&plugin, bank::demo(json!({}))).unwrap();
    std::fs::write(&example, statement().to_string()).unwrap();
    let said = check::run(&plugin, Some(&example)).unwrap();
    assert!(said.contains("Received") && said.contains("do not explain 1000.00"), "{said}");
    std::fs::write(&example, "Receipt").unwrap();
    assert!(check::run(&plugin, Some(&example)).unwrap().contains("does not recognize"));
    std::fs::write(&example, statement().to_string().replace("2027-01-13", "2020-01-13")).unwrap();
    assert!(check::run(&plugin, Some(&example)).unwrap_err().contains("2020-01-13"));
}
