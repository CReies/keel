//! Starting over from Settings. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

mod common;

use common::*;
use keel_infrastructure::start_over::KEPT;
use serde_json::{Value, json};

#[tokio::test]
async fn leaves_keel_as_new_and_what_was_imported_can_come_back() {
    let p = TestApp::logged_in().await;
    let new_categories = p.ok("GET", "/api/categories", Value::Null).await;
    let a = p.account("North Bank", "COP", 100_000_00).await;
    p.ok("POST", "/api/transactions", tx("expense", &a, 5_000_00, "2027-03-02")).await;
    let own = json!({ "name": "Made up hobby", "kind": "expense", "parent_id": null });
    p.ok("POST", "/api/categories", own).await;
    let reading = |account: &str| {
        json!({ "file": "a.csv", "readings": [{ "account_id": account, "product": null,
            "rows": [{ "date": "2027-01-15", "amount": -700, "description": "" }], "cutoffs": [] }] })
    };
    p.ok("POST", "/api/imports/reading", reading(&a)).await;

    p.ok("POST", "/api/start-over", Value::Null).await;

    // The session goes on, and nothing of before is left.
    assert_eq!(p.ok("GET", "/api/accounts", Value::Null).await, json!([]));
    assert_eq!(p.ok("GET", "/api/categories", Value::Null).await, new_categories);
    let left =
        p.db.write(|c| {
            let tables: Vec<String> = c
                .prepare("SELECT name FROM sqlite_schema WHERE type = 'table'")?
                .query_map([], |f| f.get(0))?
                .collect::<Result<_, _>>()?;
            let mut left = vec![];
            for t in tables {
                let sql = format!("SELECT count(*) FROM \"{t}\"");
                let rows: i64 = c.query_row(&sql, [], |f| f.get(0))?;
                if rows > 0 && t != "categories" && !KEPT.contains(&t.as_str()) {
                    left.push(t);
                }
            }
            Ok(left)
        })
        .await
        .unwrap();
    assert_eq!(left, Vec::<String>::new());

    let b = p.account("North Bank", "COP", 0).await;
    let again = p.ok("POST", "/api/imports/reading/preview", reading(&b)).await;
    assert_eq!(again[0]["rows"][0]["status"], "new");

    let backups = p.ok("GET", "/api/backups", Value::Null).await;
    let names: Vec<&str> =
        backups.as_array().unwrap().iter().map(|r| r["name"].as_str().unwrap()).collect();
    assert!(names.iter().any(|n| n.starts_with("before-delete-all")), "{names:?}");
}
