//! All or nothing: a change that fails halfway, a preview and a repeated request leave the database
//! as it was. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use common::*;
use serde_json::{Value, json};
use uuid::Uuid;

/// Everything is rejected with that code, and nothing of it stays.
async fn fails(p: &TestApp, method: &str, path: &str, body: Value, code: &str) {
    let before = state_of(&p.db).await;
    let (status, v) = p.request(method, path, body).await;
    assert!(status.is_client_error(), "{method} {path}: {v}");
    assert_eq!(v["code"], code, "{method} {path}");
    assert_eq!(state_of(&p.db).await, before, "{method} {path}: {code}");
}

fn new_account(id: &str, name: &str, kind: &str) -> Value {
    json!({ "id": id, "name": name, "kind": kind, "currency": "COP", "charges_gmf": false,
        "opening_balance": 5_000_00, "opening_date": "2027-01-01" })
}

#[tokio::test]
async fn a_transaction_that_fails_halfway_leaves_nothing() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 100_000_00).await;
    let b = p.account("South Wallet", "COP", 0).await;
    let path = "/api/transactions";
    let good = with(
        tx("expense", &a, 1_000_00, "2027-03-02"),
        json!({ "category_id": "mercado", "tags": ["house"] }),
    );
    let bad = |fields: Value| with(good.clone(), fields);
    // In the order in which it is written: the entries, what it means for a card and the tags.
    let half = json!({ "category_id": "mercado", "amount": 1 });
    let splits = json!({ "category_id": null, "splits": [half, half] });
    let detail = json!({ "nature": "purchase", "installments": 1, "with_interest": false,
        "annual_rate": null, "target_id": null });
    let long = "t".repeat(41);
    fails(&p, "POST", path, bad(json!({ "category_id": "nothing" })), "category_not_found").await;
    fails(&p, "POST", path, bad(json!({ "account_id": "nothing" })), "account_not_found").await;
    fails(&p, "POST", path, bad(splits), "splits_mismatch").await;
    fails(&p, "POST", path, bad(json!({ "card": detail })), "not_a_card").await;
    fails(&p, "POST", path, bad(json!({ "tags": ["new", long] })), "tag_too_long").await;

    // What failed did not take the identifier: corrected, it is saved.
    let saved = p.ok("POST", path, good.clone()).await;
    assert_eq!(saved["version"], 1);
    let one = format!("{path}/{}", good["id"].as_str().unwrap());
    let transfer = json!({ "version": 1, "kind": "transfer", "category_id": null,
        "to_account_id": b, "amount": 7 });
    let edit = |fields: Value| with(with(good.clone(), transfer.clone()), fields);
    fails(&p, "PUT", &one, edit(json!({ "tags": ["new", long] })), "tag_too_long").await;
    fails(&p, "PUT", &one, edit(json!({ "to_account_id": a })), "same_account").await;
    assert_eq!(p.ok("GET", &one, Value::Null).await, saved);

    // The last one of a list fails: the ones before it are not brought back.
    let (other, back) = (tx("income", &b, 1, "2027-03-02"), tx("expense", &b, 1, "2027-03-02"));
    p.ok("POST", path, other.clone()).await;
    p.ok("POST", path, back.clone()).await;
    for t in [&good, &other, &back] {
        let id = t["id"].as_str().unwrap();
        p.ok("DELETE", &format!("{path}/{id}?version=1"), Value::Null).await;
    }
    let archive = json!({ "version": 1, "name": "South Wallet", "kind": "bank",
        "charges_gmf": false, "archived": true });
    p.ok("PUT", &format!("/api/accounts/{b}"), archive).await;
    let ids = json!({ "ids": [good["id"], other["id"]] });
    fails(&p, "POST", &format!("{path}/restore"), ids, "account_archived").await;
}

#[tokio::test]
async fn an_account_is_created_once_with_its_opening_or_not_at_all() {
    let p = TestApp::logged_in().await;
    let (path, id) = ("/api/accounts", Uuid::now_v7().to_string());
    let d = new_account(&id, "North Bank", "bank");
    let late = with(d.clone(), json!({ "opening_date": "1980-01-01" }));
    fails(&p, "POST", path, late, "date_out_of_range").await;
    let huge = with(d.clone(), json!({ "opening_balance": i64::MAX }));
    fails(&p, "POST", path, huge, "amount_too_large").await;

    let first = p.ok("POST", path, d.clone()).await;
    assert_eq!((&first["balance"], &first["transactions"]), (&json!(5_000_00), &json!(1)));
    let before = state_of(&p.db).await;
    assert_eq!(p.ok("POST", path, d.clone()).await, first);
    assert_eq!(state_of(&p.db).await, before);
    let same = with(d, json!({ "id": Uuid::now_v7().to_string(), "name": "north bank" }));
    fails(&p, "POST", path, same, "account_name_taken").await;
}

#[tokio::test]
async fn a_repeated_transaction_writes_nothing() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 100_000_00).await;
    let b = p.account("South Wallet", "COP", 0).await;
    let path = "/api/transactions";
    let t = with(
        tx("transfer", &a, 1_000_00, "2027-03-02"),
        json!({ "to_account_id": b, "charges_gmf": true, "to_date": "2027-03-04", "tags": ["x"] }),
    );
    let first = p.ok("POST", path, t.clone()).await;
    let before = state_of(&p.db).await;
    assert_eq!(p.ok("POST", path, t.clone()).await, first);
    assert_eq!(state_of(&p.db).await, before);
    let other = with(t, json!({ "note": "another" }));
    fails(&p, "POST", path, other, "transaction_already_saved").await;
}

#[tokio::test]
async fn a_preview_shows_what_would_happen_and_saves_nothing() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    p.ok("POST", "/api/transactions", tx("expense", &a, 5_00, "2027-01-14")).await;
    let row =
        |date: &str, amount: i64| json!({ "date": date, "amount": amount, "description": "" });
    let d = json!({ "file": "a.csv", "readings": [{ "account_id": a, "product": null,
        "rows": [row("2027-01-15", -5_00), row("2027-01-20", -7_00)],
        "cutoffs": [{ "to": "2027-01-31", "balance": -12_00 }] }] });
    let before = state_of(&p.db).await;
    let shown = p.ok("POST", "/api/imports/reading/preview", d.clone()).await;
    let again = p.ok("POST", "/api/imports/reading/preview", d.clone()).await;
    assert_eq!(state_of(&p.db).await, before);
    assert_eq!(shown[0]["comparisons"], again[0]["comparisons"]);
    let status = |v: &Value| -> Vec<Value> {
        v[0]["rows"].as_array().unwrap().iter().map(|r| r["status"].clone()).collect()
    };
    assert_eq!(status(&shown), ["matches", "new"]);

    // It shows what then happens.
    let saved = p.ok("POST", "/api/imports/reading", d).await;
    assert_eq!(status(&saved), status(&shown));
    assert_eq!(saved[0]["comparisons"], shown[0]["comparisons"]);
    assert_eq!(p.balance(&a).await, -12_00);
}
