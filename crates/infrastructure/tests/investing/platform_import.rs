//! The statements of a platform: what comes in, what is compared and what undoing it means.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::StatusCode;
use common::{TestApp, bank, broker::january, tx, with};
use serde_json::{Value, json};
use uuid::Uuid;

const IMPORT: &str = "/api/imports/investments";
const PREVIEW: &str = "/api/imports/investments/preview";

async fn read(p: &TestApp, statements: &[Value]) -> Value {
    let files: Vec<_> = statements.iter().map(|s| bank::file("a.pdf", s)).collect();
    let v = p.ok("POST", "/api/imports/statements", json!(files)).await;
    assert_eq!((&v["unread"], &v["products"]), (&json!([]), &json!([])));
    v["platforms"][0].clone()
}

/// What the web sends if nobody changes anything: what was recognized, and the rest as new.
fn reading(found: &Value, account: &str) -> Value {
    let assets: Vec<Value> = found["assets"].as_array().unwrap().iter().map(target).collect();
    json!({ "file": "a.pdf", "place": { "account_id": account, "name": found["name"] },
        "statements": found["statements"], "assets": assets })
}

fn target(asset: &Value) -> Value {
    let id = asset["asset_id"].as_str().map_or_else(|| Uuid::now_v7().to_string(), str::to_owned);
    json!({ "code": asset["code"], "asset_id": id, "name": asset["name"] })
}

fn statuses(v: &Value, list: &str) -> Vec<String> {
    let text = |x: &Value| x["status"].as_str().unwrap().to_owned();
    v[list].as_array().unwrap().iter().map(text).collect()
}

async fn holding(p: &TestApp) -> Value {
    p.ok("GET", "/api/investments", Value::Null).await["accounts"][0].clone()
}

/// The account of the platform, already with an asset of ten units bought by hand.
async fn by_hand(p: &TestApp, units: &str, amount: i64) -> (String, String) {
    let (account, asset) = (Uuid::now_v7().to_string(), Uuid::now_v7().to_string());
    let place = json!({ "account_id": account, "name": "Demo Broker", "currency": "USD" });
    let new = json!({ "id": asset, "place": place, "name": "Demo Corp", "kind": "stock",
        "fund_code": null });
    p.ok("POST", "/api/assets", new).await;
    operate(p, &asset, "buy", "2027-01-06", units, amount).await;
    (account, asset)
}

async fn operate(p: &TestApp, asset: &str, kind: &str, date: &str, units: &str, amount: i64) {
    let d = json!({ "id": Uuid::now_v7().to_string(), "version": 0, "date": date, "kind": kind,
        "units": units, "amount": amount, "fee": 0, "fx": null });
    p.ok("PUT", &format!("/api/assets/{asset}/operations"), d).await;
}

#[tokio::test]
async fn a_statement_is_seen_first_comes_in_once_and_can_be_undone() {
    let p = TestApp::with_broker().await;
    let found = read(&p, &[january()]).await;
    assert_eq!((&found["name"], &found["account_id"]), (&json!("Demo Broker"), &Value::Null));
    assert_eq!(found["assets"][0]["asset_id"], Value::Null);
    let account = Uuid::now_v7().to_string();
    let d = reading(&found, &account);

    let v = p.ok("POST", PREVIEW, d.clone()).await;
    assert_eq!(statuses(&v, "operations"), ["new", "new", "new"]);
    assert_eq!(p.ok("GET", "/api/accounts", Value::Null).await, json!([]));

    let v = p.ok("POST", IMPORT, d.clone()).await;
    assert_eq!(
        v["comparisons"][0],
        json!({ "to": "2027-01-18", "bank": 1_158_50, "keel": 1_158_50 })
    );
    assert_eq!((&v["units"][0]["platform"], &v["units"][0]["keel"]), (&json!("35"), &json!("35")));
    // Money from an account is not income.
    assert_eq!(v["cash"][0]["transaction"]["kind"], "adjustment");
    assert_eq!(v["cash"][1]["transaction"]["kind"], "income");
    let h = holding(&p).await;
    assert_eq!((&h["cash"], &h["assets"][0]["units"]), (&json!(1_158_50), &json!("35")));
    assert_eq!(
        (&h["assets"][0]["dividends"], &h["assets"][0]["name"]),
        (&json!(5_00), &json!("Demo Corp"))
    );

    // Again: it knows whose it is and nothing is repeated.
    let found = read(&p, &[january()]).await;
    assert_eq!(found["account_id"], json!(account));
    assert_eq!(found["assets"][0]["asset_id"], h["assets"][0]["id"]);
    let v = p.ok("POST", IMPORT, reading(&found, &account)).await;
    assert_eq!(statuses(&v, "operations"), vec!["already_imported"; 3]);
    assert_eq!(statuses(&v, "cash"), vec!["already_imported"; 2]);

    let imports = p.ok("GET", "/api/imports", Value::Null).await;
    assert_eq!((&imports[1]["operations"], &imports[1]["transactions"]), (&json!(3), &json!(2)));
    assert_eq!(imports[0]["operations"], 0);
    let undo = format!("/api/imports/{}/undo", imports[1]["id"].as_str().unwrap());
    let v = p.ok("POST", &undo, Value::Null).await;
    assert_eq!(v, json!({ "deleted": 5, "kept": [] }));
    assert_eq!(p.ok("GET", "/api/accounts", Value::Null).await, json!([]));
}

#[tokio::test]
async fn what_was_recorded_by_hand_is_not_repeated() {
    let p = TestApp::with_broker().await;
    // A day later, and with the commission inside the amount.
    let (account, asset) = by_hand(&p, "40", 401_00).await;
    let found = read(&p, &[january()]).await;
    assert_eq!(found["account_id"], json!(account));
    assert_eq!(found["assets"][0]["asset_id"], json!(asset));
    let v = p.ok("POST", IMPORT, reading(&found, &account)).await;
    assert_eq!(statuses(&v, "operations"), ["matches", "new", "new"]);
    assert_eq!(holding(&p).await["assets"][0]["units"], "35");
    // Undoing it leaves what was already there.
    let id = p.ok("GET", "/api/imports", Value::Null).await[0]["id"].clone();
    p.ok("POST", &format!("/api/imports/{}/undo", id.as_str().unwrap()), Value::Null).await;
    assert_eq!(holding(&p).await["assets"][0]["units"], "40");
}

#[tokio::test]
async fn warns_when_the_units_are_not_the_ones_of_keel() {
    let p = TestApp::with_broker().await;
    // The first statement there is: what was bought before is not in it.
    let sale = json!({ "asset": "DEMO", "date": "2027-01-12", "kind": "sell", "units": "5",
        "amount": 55_00, "fee": 0 });
    let buy = json!({ "asset": "DEMO", "date": "2027-01-13", "kind": "buy", "units": "2",
        "amount": 20_00, "fee": 0 });
    let s = with(january(), json!({ "operations": [sale, buy], "cash": [] }));
    let found = read(&p, &[s]).await;
    let account = Uuid::now_v7().to_string();
    let v = p.ok("POST", IMPORT, reading(&found, &account)).await;
    // Nothing is sold without having it: it stays out, and it is said.
    assert_eq!(statuses(&v, "operations"), ["missing_units", "new"]);
    assert_eq!((&v["units"][0]["platform"], &v["units"][0]["keel"]), (&json!("35"), &json!("2")));
    assert_eq!(v["comparisons"][0]["keel"], 980_00);
}

#[tokio::test]
async fn the_money_joins_the_other_half_in_the_bank_in_any_order() {
    for bank_first in [true, false] {
        let p = TestApp::with_broker().await;
        p.upload(
            "/api/plugins/file",
            bank::demo(json!({ "products": [
            { "code": "demo", "name": "Demo", "kind": "wallet", "currency": "USD" }] })),
        )
        .await;
        let wallet = p.account("Demo", "USD", 900_00).await;
        let rows = [bank::row("2027-01-03", "Broker", -500_00)];
        let from_bank = json!({ "file": "b.pdf", "readings": [{ "account_id": wallet,
            "product": "demo", "rows": rows, "cutoffs": [] }] });
        let account = Uuid::now_v7().to_string();
        let platform = reading(&read(&p, &[january()]).await, &account);
        let last = if bank_first {
            p.ok("POST", "/api/imports/reading", from_bank).await;
            let v = p.ok("POST", IMPORT, platform).await;
            v["cash"][0].clone()
        } else {
            p.ok("POST", IMPORT, platform).await;
            let v = p.ok("POST", "/api/imports/reading", from_bank).await;
            v[0]["rows"][0].clone()
        };
        assert_eq!(last["status"], "transfer", "bank first: {bank_first}");
        assert_eq!(last["transaction"]["kind"], "transfer");
        assert_eq!(p.balance(&wallet).await, 400_00);
        assert_eq!(holding(&p).await["cash"], 1_158_50);
    }
}

#[tokio::test]
async fn an_import_that_something_needs_is_not_undone() {
    let p = TestApp::with_broker().await;
    let found = read(&p, &[january()]).await;
    p.ok("POST", IMPORT, reading(&found, &Uuid::now_v7().to_string())).await;
    let asset = holding(&p).await["assets"][0]["id"].as_str().unwrap().to_owned();
    operate(&p, &asset, "sell", "2027-02-01", "30", 300_00).await;
    let id = p.ok("GET", "/api/imports", Value::Null).await[0]["id"].clone();
    let undo = format!("/api/imports/{}/undo", id.as_str().unwrap());
    let (status, v) = p.request("POST", &undo, Value::Null).await;
    assert_eq!(
        (status, &v["code"]),
        (StatusCode::UNPROCESSABLE_ENTITY, &json!("not_enough_units"))
    );
    assert_eq!(holding(&p).await["assets"][0]["units"], "5");
}

#[tokio::test]
async fn what_comes_back_from_the_device_is_checked_again() {
    let p = TestApp::with_broker().await;
    let found = read(&p, &[january()]).await;
    let account = Uuid::now_v7().to_string();
    let good = reading(&found, &account);
    let pesos = p.account("Pesos", "COP", 0).await;
    let of = |fields: Value| with(good.clone(), fields);
    let mut huge = good.clone();
    huge["statements"][0]["cash"][0]["amount"] = json!(i64::MAX);
    let mut other = good.clone();
    other["statements"][0]["platform"] = json!("other");
    for (d, code) in [
        (of(json!({ "statements": [] })), "invalid_data"),
        (of(json!({ "assets": [] })), "invalid_data"),
        (of(json!({ "place": { "account_id": pesos } })), "not_an_investment"),
        (huge, "invalid_data"),
        (other, "invalid_data"),
    ] {
        assert_eq!(p.request("POST", PREVIEW, d).await.1["code"], code);
    }
    // What someone does not want stays out.
    let v = p.ok("POST", IMPORT, of(json!({ "skip_operations": [1, 2], "skip_cash": [1] }))).await;
    assert_eq!(statuses(&v, "operations"), ["new", "skipped", "skipped"]);
    assert_eq!(statuses(&v, "cash"), ["new", "skipped"]);
}

#[tokio::test]
async fn a_missing_statement_is_noticed() {
    let p = TestApp::with_broker().await;
    let march = with(
        january(),
        json!({ "from": "2027-03-01", "to": "2027-03-10",
        "opening_cash": 9_00, "final_cash": 9_00, "cash": [], "operations": [] }),
    );
    let found = read(&p, &[march, january(), january()]).await;
    assert_eq!(found["duplicates"], 1);
    assert_eq!(found["gaps"], json!([["2027-01-18", "2027-03-01"]]));
}

/// A person who moves their own money by hand: the entry of the statement is the same one.
#[tokio::test]
async fn a_transfer_recorded_by_hand_is_recognized() {
    let p = TestApp::with_broker().await;
    let (account, _) = by_hand(&p, "1", 10_00).await;
    let wallet = p.account("Wallet", "USD", 900_00).await;
    let transfer =
        with(tx("transfer", &wallet, 500_00, "2027-01-04"), json!({ "to_account_id": account }));
    p.ok("POST", "/api/transactions", transfer).await;
    let found = read(&p, &[january()]).await;
    let v = p.ok("POST", PREVIEW, reading(&found, &account)).await;
    assert_eq!(statuses(&v, "cash"), ["matches", "new"]);
}
