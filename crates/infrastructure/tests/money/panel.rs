//! What the dashboard and the phone without a connection ask for. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::StatusCode;
use common::*;
use serde_json::{Value, json};
use uuid::Uuid;

fn id() -> String {
    Uuid::now_v7().to_string()
}

#[tokio::test]
async fn a_period_is_compared_with_the_one_chosen() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 0).await;
    for (day, amount) in [
        ("2026-03-10", 7_000),
        ("2026-03-20", 9_000),
        ("2026-07-01", 100_000),
        ("2027-02-10", 10_000),
        ("2027-03-02", 30_000),
        ("2027-03-02", 5_000),
        ("2027-03-09", 1_000),
    ] {
        let t = with(tx("expense", &a, amount, day), json!({ "category_id": "mercado" }));
        p.ok("POST", "/api/transactions", t).await;
    }
    let ask = async |query: &str| p.ok("GET", &format!("/api/summary?{query}"), Value::Null).await;
    let v = ask("from=2027-03-01&to=2027-03-31").await;
    let m = &v["currencies"][0];
    assert_eq!(
        (m["expenses"].as_i64(), m["previous_expenses"].as_i64()),
        (Some(36_000), Some(10_000))
    );
    assert_eq!(
        m["days"],
        json!([{ "date": "2027-03-02", "total": 35_000 }, { "date": "2027-03-09", "total": 1_000 }])
    );
    assert_eq!(m["previous_days"], json!([{ "date": "2027-02-10", "total": 10_000 }]));
    assert_eq!(
        m["categories"],
        json!([{ "category_id": "mercado", "total": 36_000, "previous": 10_000 }])
    );

    // A year before, up to the same day. What was spent in between belongs to neither.
    let v = ask("from=2027-03-01&to=2027-03-31&compare=year").await;
    assert_eq!(v["previous"], json!({ "from": "2026-03-01", "to": "2026-03-15" }));
    let m = &v["currencies"][0];
    assert_eq!(
        (m["expenses"].as_i64(), m["previous_expenses"].as_i64()),
        (Some(36_000), Some(7_000))
    );

    let v = ask("from=2027-03-02&to=2027-03-02").await;
    assert_eq!(v["previous"], json!({ "from": "2027-03-01", "to": "2027-03-01" }));
    let r = p.request("GET", "/api/summary?from=2027-03-02&to=2027-03-01", Value::Null).await;
    assert_eq!((r.0, &r.1["code"]), (StatusCode::UNPROCESSABLE_ENTITY, &json!("invalid_date")));
}

#[tokio::test]
async fn the_trend_ends_in_what_the_accounts_are_worth() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("North Bank", "COP", 20_000_000_00).await;
    let other = p.account("South Wallet", "COP", 0).await;
    p.account("Dólares", "USD", 100_00).await;
    p.ok("POST", "/api/transactions", tx("expense", &bank, 1_000_00, "2027-01-20")).await;
    p.ok("POST", "/api/transactions", tx("income", &bank, 5_000_00, "2027-02-20")).await;
    // It leaves in one month and arrives in the next one: meanwhile it is in neither.
    let t = with(
        tx("transfer", &bank, 300_00, "2027-02-28"),
        json!({ "to_account_id": other, "to_date": "2027-03-01" }),
    );
    p.ok("POST", "/api/transactions", t).await;
    // Not yet.
    p.ok("POST", "/api/transactions", tx("expense", &bank, 777_00, "2027-03-31")).await;
    let cdt = json!({ "id": id(), "place": { "account_id": id(), "name": "CDT" }, "name": "CDT",
        "terms": { "principal": 10_000_000_00, "annual": "10", "opened": "2027-02-15",
            "maturity": "2028-02-15", "day_count": "360", "payout": "maturity", "withholding": "4" },
        "funding": { "transaction_id": id(), "account_id": bank, "charges_gmf": false } });
    p.ok("POST", "/api/cdts", cdt).await;

    let v = p.ok("GET", "/api/trends", Value::Null).await;
    assert_eq!((v[0]["currency"].as_str(), v[1]["currency"].as_str()), (Some("COP"), Some("USD")));
    let months = v[0]["months"].as_array().unwrap();
    let column = |k: &str| months.iter().map(|m| m[k].as_i64().unwrap()).collect::<Vec<_>>();
    assert_eq!(column("income"), [0, 5_000_00, 0]);
    assert_eq!(column("expenses"), [1_000_00, 0, 0]);
    let worth = column("worth");
    assert_eq!(worth[0], 19_999_000_00);
    // The CDT already earned something in February; the money on its way is not there.
    assert!(worth[1] > 20_003_700_00 && worth[1] < 20_050_000_00, "{}", worth[1]);
    assert_eq!(months[2]["to"], "2027-03-15");
    let total = async |p: &TestApp| {
        let v = p.ok("GET", "/api/accounts", Value::Null).await;
        let own = v.as_array().unwrap().iter().filter(|a| a["currency"] == "COP");
        own.map(|a| a["value"].as_i64().unwrap()).sum::<i64>()
    };
    assert_eq!(worth[2], total(&p).await);

    // Two years later: twelve months, and the last one still matches.
    p.go_to("2029-01-10").await;
    let v = p.ok("GET", "/api/trends", Value::Null).await;
    let months = v[0]["months"].as_array().unwrap();
    assert_eq!((months.len(), months[0]["from"].as_str()), (12, Some("2028-02-01")));
    assert_eq!(months[11]["worth"], total(&p).await);
    // Seen from the past, nothing later counts.
    let v = p.ok("GET", "/api/trends?month=2027-01-15", Value::Null).await;
    let months = v[0]["months"].as_array().unwrap();
    assert_eq!((months.len(), months[0]["worth"].as_i64()), (1, Some(19_999_000_00)));
}

#[tokio::test]
async fn past_months_do_not_know_what_was_sold_or_closed_later() {
    let mut p = TestApp::logged_in().await;
    let place = id();
    let asset = id();
    p.ok(
        "POST",
        "/api/assets",
        json!({ "id": asset, "place": { "account_id": place, "name": "Broker" },
            "name": "Stock", "kind": "stock", "fund_code": null }),
    )
    .await;
    let operate = async |p: &TestApp, kind: &str, day: &str, units: &str, amount: i64| {
        let o = json!({ "id": id(), "version": 0, "date": day, "kind": kind, "units": units,
            "amount": amount, "fee": 0, "fx": null });
        p.ok("PUT", &format!("/api/assets/{asset}/operations"), o).await;
    };
    let mut opening = tx("adjustment", &place, 1_000_00, "2027-01-05");
    opening["description"] = json!("Contribution");
    p.ok("POST", "/api/transactions", opening).await;
    operate(&p, "buy", "2027-01-10", "10", 1_000_00).await;
    p.go_to("2027-03-20").await;
    operate(&p, "sell", "2027-03-18", "10", 1_500_00).await;
    let v = p.ok("GET", "/api/trends", Value::Null).await;
    let worth: Vec<_> =
        v[0]["months"].as_array().unwrap().iter().map(|m| m["worth"].as_i64().unwrap()).collect();
    assert_eq!(worth, [1_000_00, 1_000_00, 1_500_00]);
}

/// What the phone relies on when it does not know whether its expense arrived.
#[tokio::test]
async fn an_expense_sent_again_is_there_once_and_stays_deleted() {
    let p = TestApp::logged_in().await;
    let a = p.account("North Bank", "COP", 100_000).await;
    let t = tx("expense", &a, 5_000, "2027-03-01");
    let path = format!("/api/transactions/{}", t["id"].as_str().unwrap());
    assert_eq!(p.request("GET", &path, Value::Null).await.0, StatusCode::NOT_FOUND);
    let (x, y) = tokio::join!(
        p.ok("POST", "/api/transactions", t.clone()),
        p.ok("POST", "/api/transactions", t.clone())
    );
    assert_eq!(x["id"], y["id"]);
    assert_eq!(p.balance(&a).await, 95_000);
    assert_eq!(p.ok("GET", &path, Value::Null).await, x);

    // Corrected on the phone before knowing it had arrived.
    let fixed = with(t.clone(), json!({ "amount": 6_000 }));
    let r = p.request("POST", "/api/transactions", fixed.clone()).await;
    assert_eq!((r.0, &r.1["code"]), (StatusCode::CONFLICT, &json!("transaction_already_saved")));
    p.ok("PUT", &path, with(fixed, json!({ "version": 1 }))).await;
    assert_eq!(p.balance(&a).await, 94_000);

    p.ok("DELETE", &format!("{path}?version=2"), Value::Null).await;
    let r = p.request("POST", "/api/transactions", t).await;
    assert_eq!((r.0, &r.1["code"]), (StatusCode::NOT_FOUND, &json!("transaction_not_found")));
    assert_eq!(p.balance(&a).await, 100_000);
}
