//! Starting over from Settings. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

mod common;

use common::*;
use serde_json::{Value, json};

#[tokio::test]
async fn deletes_every_transaction_but_the_opening_balances() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 100_000_00).await;
    let b = p.account("South Wallet", "COP", 0).await;
    p.ok("POST", "/api/transactions", tx("expense", &a, 5_000_00, "2027-03-02")).await;
    let transfer = with(tx("transfer", &a, 1_000_00, "2027-03-03"), json!({ "to_account_id": b }));
    p.ok("POST", "/api/transactions", transfer.clone()).await;
    let reading = json!({ "file": "a.csv", "readings": [{ "account_id": a, "product": null,
        "rows": [{ "date": "2027-01-15", "amount": -700, "description": "" }], "cutoffs": [] }] });
    p.ok("POST", "/api/imports/reading", reading.clone()).await;

    let done = p.ok("POST", "/api/transactions/delete-all", Value::Null).await;
    assert_eq!(done["applied"], 3);
    assert_eq!((p.balance(&a).await, p.balance(&b).await), (100_000_00, 0));

    // A request of before, sent again, does not bring anything back.
    let (status, _) = p.request("POST", "/api/transactions", transfer).await;
    assert_eq!(status, 404);
    assert_eq!(p.balance(&b).await, 0);
    // What had been imported can be imported again.
    let again = p.ok("POST", "/api/imports/reading/preview", reading).await;
    assert_eq!(again[0]["rows"][0]["status"], "new");

    let backups = p.ok("GET", "/api/backups", Value::Null).await;
    let names: Vec<&str> =
        backups.as_array().unwrap().iter().map(|r| r["name"].as_str().unwrap()).collect();
    assert!(names.iter().any(|n| n.starts_with("before-delete-all")), "{names:?}");
}
