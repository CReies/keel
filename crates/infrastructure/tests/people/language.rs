//! The language Keel speaks to each person. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use common::{TestApp, tx};
use serde_json::{Value, json};
use std::fs;
use std::path::Path;

async fn name_of(p: &TestApp, id: &str) -> String {
    let all = p.ok("GET", "/api/categories", Value::Null).await;
    let found = all.as_array().unwrap().iter().find(|c| c["id"] == id).unwrap();
    found["name"].as_str().unwrap().to_owned()
}

#[tokio::test]
async fn each_person_chooses_a_language() {
    let p = TestApp::logged_in().await;
    assert_eq!(p.ok("GET", "/api/language", Value::Null).await["language"], Value::Null);

    // What the person renamed is theirs.
    let mine = json!({ "name": "Gatos", "archived": false });
    p.ok("PUT", "/api/categories/mascotas", mine).await;
    let said = p.ok("PUT", "/api/language", json!({ "language": "de" })).await;
    assert_eq!(said["language"], "de");
    assert_eq!(name_of(&p, "mercado").await, "Lebensmittel");
    assert_eq!(name_of(&p, "mascotas").await, "Gatos");

    let account = p.account("Bank Eins", "COP", 10_000_00).await;
    p.ok("POST", "/api/transactions", tx("expense", &account, 1_000_00, "2027-03-10")).await;
    let all = p.ok("GET", "/api/transactions", Value::Null).await.to_string();
    assert!(all.contains("Anfangssaldo"), "{all}");

    // Going through all of them leaves the names as they were.
    for l in ["ru", "fr", "en", "es"] {
        p.ok("PUT", "/api/language", json!({ "language": l })).await;
    }
    assert_eq!(name_of(&p, "mercado").await, "Mercado");
    assert_eq!(name_of(&p, "intereses").await, "Intereses");

    let (status, _) = p.request("PUT", "/api/language", json!({ "language": "xx" })).await;
    assert!(status.is_client_error());
}

fn sources(dir: &Path, out: &mut String) {
    for entry in fs::read_dir(dir).unwrap() {
        let path = entry.unwrap().path();
        if path.is_dir() {
            sources(&path, out);
        } else if path.extension().is_some_and(|e| e == "rs") && !path.ends_with("tests.rs") {
            out.push_str(&fs::read_to_string(&path).unwrap());
        }
    }
}

/// A text that is said has to be in the catalogs, and what nobody says has to leave them.
#[test]
fn the_catalogs_have_what_the_server_says() {
    let root = Path::new(env!("CARGO_MANIFEST_DIR")).join("..");
    let mut code = String::new();
    sources(&root.join("application/src"), &mut code);
    sources(&root.join("infrastructure/src"), &mut code);
    // Long ones are written in several lines.
    let code: String = code.split("\\\n").map(str::trim_start).collect();

    let file = root.join("../languages/en/server.json");
    let texts: serde_json::Map<String, Value> =
        serde_json::from_str(&fs::read_to_string(file).unwrap()).unwrap();
    let unused: Vec<_> = texts.keys().filter(|t| !code.contains(&format!("\"{t}\""))).collect();
    assert!(unused.is_empty(), "nobody says {unused:?}");

    for call in ["say(\"", "say_with(\"", "say_with(\n"] {
        for rest in code.split(call).skip(1) {
            let text = rest.trim_start().trim_start_matches('"').split('"').next().unwrap();
            // The one in the tests of the module itself.
            if text != "Nadie tradujo esto" {
                assert!(texts.contains_key(text), "nobody translated {text:?}");
            }
        }
    }
}
