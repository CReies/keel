//! Scheduled payments end to end, with a clock that moves. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::StatusCode;
use common::*;
use keel_infrastructure::schedules::occurrences::catch_up;
use serde_json::{Value, json};
use uuid::Uuid;

const PRICE: i64 = 38_900_00;

fn every(n: u32, unit: &str, start: &str) -> Value {
    json!({ "start": start, "unit": unit, "every": n, "month_end": false, "until": null })
}

/// Monthly, for the 38,900 of a subscription.
fn data(account: &str, start: &str, automatic: bool) -> Value {
    json!({ "name": "Streamly", "kind": "expense", "account_id": account, "to_account_id": null,
        "category_id": "suscripciones-y-celular", "charges_gmf": false, "subscription": true,
        "automatic": automatic, "recurrence": every(1, "month", start) })
}

async fn add(p: &TestApp, d: Value) -> String {
    let id = Uuid::now_v7().to_string();
    let amount = d.get("amount").cloned().unwrap_or(json!(PRICE));
    p.ok("POST", "/api/schedules", with(d, json!({ "id": id, "amount": amount }))).await;
    id
}

async fn detail(p: &TestApp, id: &str) -> Value {
    p.ok("GET", &format!("/api/schedules/{id}"), Value::Null).await
}

async fn schedule(p: &TestApp, id: &str) -> Value {
    detail(p, id).await["schedule"].clone()
}

fn dates(list: &Value) -> Vec<&str> {
    list.as_array().unwrap().iter().map(|o| o["date"].as_str().unwrap()).collect()
}

fn record(date: &str, amount: i64) -> Value {
    json!({ "action": "record", "date": date, "amount": amount, "update_price": false })
}

fn on(id: &str, date: &str) -> String {
    format!("/api/schedules/{id}/occurrences/{date}")
}

/// Date and amount of every transaction except the opening balances, in order.
async fn transactions(p: &TestApp) -> Vec<(String, i64)> {
    let v = p.ok("GET", "/api/transactions?limit=200", Value::Null).await;
    let mut list: Vec<_> = v["transactions"]
        .as_array()
        .unwrap()
        .iter()
        .filter(|t| t["kind"] != "opening")
        .map(|t| (t["date"].as_str().unwrap().into(), t["entries"][0]["amount"].as_i64().unwrap()))
        .collect();
    list.sort();
    list
}

async fn status(p: &TestApp, id: &str, status: &str) -> Value {
    let version = schedule(p, id).await["version"].clone();
    let path = format!("/api/schedules/{id}/status");
    p.ok("PUT", &path, json!({ "version": version, "status": status })).await
}

async fn price(p: &TestApp, id: &str, from: &str, amount: i64) -> (StatusCode, Value) {
    let version = schedule(p, id).await["version"].clone();
    let path = format!("/api/schedules/{id}/price");
    p.request("PUT", &path, json!({ "version": version, "from": from, "amount": amount })).await
}

#[tokio::test]
async fn an_automatic_one_is_recorded_once_even_after_days_off() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-31", true)).await;
    assert!(transactions(&p).await.is_empty(), "it has not arrived yet");

    // Off from March to July: each month enters on its own day.
    p.go_to("2027-07-02").await;
    p.restart().await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 4);
    let expected = [
        ("2027-03-31".to_owned(), -PRICE),
        ("2027-04-30".to_owned(), -PRICE),
        ("2027-05-31".to_owned(), -PRICE),
        ("2027-06-30".to_owned(), -PRICE),
    ];
    assert_eq!(transactions(&p).await, expected);

    // Neither restarting, nor two at once, nor a clock that goes back repeats any.
    p.restart().await;
    let (a, b) = tokio::join!(catch_up(&p.state), catch_up(&p.state));
    assert_eq!((a.unwrap(), b.unwrap()), (0, 0));
    p.go_to("2027-05-01").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 0);
    p.go_to("2027-07-02").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 0);
    assert_eq!(transactions(&p).await, expected);
    assert_eq!(p.balance(&bank).await, 1_000_000_00 - 4 * PRICE);
    assert_eq!(schedule(&p, &id).await["next"]["date"], "2027-07-31");
}

#[tokio::test]
async fn two_at_once_record_only_one() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    add(&p, data(&bank, "2027-03-20", true)).await;
    p.go_to("2027-03-20").await;
    let (a, b, c) = tokio::join!(catch_up(&p.state), catch_up(&p.state), catch_up(&p.state));
    assert_eq!(a.unwrap() + b.unwrap() + c.unwrap(), 1);
    assert_eq!(transactions(&p).await.len(), 1);
}

#[tokio::test]
async fn one_due_today_is_recorded_as_soon_as_it_is_created() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = Uuid::now_v7().to_string();
    let d = with(data(&bank, "2027-03-15", true), json!({ "id": id, "amount": PRICE }));
    p.ok("POST", "/api/schedules", d.clone()).await;
    // The response got lost and the phone sends it again.
    p.ok("POST", "/api/schedules", d).await;
    assert_eq!(transactions(&p).await, [("2027-03-15".to_owned(), -PRICE)]);
    let v = p.ok("GET", "/api/schedules", Value::Null).await;
    assert_eq!(v["schedules"].as_array().unwrap().len(), 1);
}

#[tokio::test]
async fn confirming_twice_records_once() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-20", false)).await;
    p.go_to("2027-05-22").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 0, "it waits for an answer");
    let s = schedule(&p, &id).await;
    assert_eq!(dates(&s["pending"]), ["2027-03-20", "2027-04-20", "2027-05-20"]);

    let body = record("2027-04-21", 40_000_00);
    let path = on(&id, "2027-04-20");
    let (a, b) =
        tokio::join!(p.request("PUT", &path, body.clone()), p.request("PUT", &path, body.clone()));
    assert_eq!((a.0, b.0), (StatusCode::OK, StatusCode::OK));
    p.restart().await;
    p.ok("PUT", &on(&id, "2027-04-20"), record("2027-05-01", 1_00)).await;
    assert_eq!(transactions(&p).await, [("2027-04-21".to_owned(), -40_000_00)]);

    p.ok("PUT", &on(&id, "2027-03-20"), json!({ "action": "skip" })).await;
    p.ok("PUT", &on(&id, "2027-03-20"), json!({ "action": "skip" })).await;
    let (code, v) = p.request("PUT", &on(&id, "2027-03-20"), record("2027-03-20", PRICE)).await;
    assert_eq!((code, &v["code"]), (StatusCode::CONFLICT, &json!("occurrence_resolved")));
    assert_eq!(dates(&schedule(&p, &id).await["pending"]), ["2027-05-20"]);

    // Deleting the transaction does not ask for it again.
    let v = p.ok("GET", "/api/transactions?kind=expense", Value::Null).await;
    let tx = &v["transactions"][0];
    let path = format!("/api/transactions/{}?version={}", tx["id"].as_str().unwrap(), 1);
    p.ok("DELETE", &path, Value::Null).await;
    let v = detail(&p, &id).await;
    assert_eq!(dates(&v["schedule"]["pending"]), ["2027-05-20"]);
    assert_eq!(v["history"][0]["status"], "deleted");
}

#[tokio::test]
async fn only_dates_of_the_schedule_can_be_answered() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 0).await;
    let id = add(&p, data(&bank, "2027-03-20", false)).await;
    // The next one can be paid early. The one after it, not yet.
    for (date, code) in [("2027-03-19", 404), ("2027-04-20", 404), ("2027-03-20", 200)] {
        let r = p.request("PUT", &on(&id, date), record("2027-03-15", PRICE)).await;
        assert_eq!(r.0.as_u16(), code, "{date}");
    }
    p.go_to("2027-03-21").await;
    let s = schedule(&p, &id).await;
    assert_eq!((dates(&s["pending"]).len(), &s["next"]["date"]), (0, &json!("2027-04-20")));
    let (code, _) = p.request("PUT", &on(&id, "2027-04-20"), record("2027-04-20", 0)).await;
    assert_eq!(code, StatusCode::UNPROCESSABLE_ENTITY);
}

#[tokio::test]
async fn an_answer_can_be_undone() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-15", false)).await;
    p.ok("PUT", &on(&id, "2027-03-15"), record("2027-03-15", PRICE)).await;
    assert_eq!(p.balance(&bank).await, 1_000_000_00 - PRICE);
    let v = p.ok("DELETE", &on(&id, "2027-03-15"), Value::Null).await;
    assert_eq!(dates(&v["schedule"]["pending"]), ["2027-03-15"]);
    assert_eq!(p.balance(&bank).await, 1_000_000_00);
    p.ok("DELETE", &on(&id, "2027-03-15"), Value::Null).await;
    p.ok("PUT", &on(&id, "2027-03-15"), record("2027-03-15", PRICE)).await;
    assert_eq!(transactions(&p).await.len(), 1);
}

#[tokio::test]
async fn a_new_price_leaves_the_history_alone() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-31", true)).await;
    p.go_to("2027-04-30").await;
    catch_up(&p.state).await.unwrap();
    let before = transactions(&p).await;

    let (code, v) = price(&p, &id, "2027-04-30", 44_900_00).await;
    assert_eq!((code, &v["code"]), (StatusCode::UNPROCESSABLE_ENTITY, &json!("price_date_taken")));
    let (code, v) = price(&p, &id, "2027-05-31", 44_900_00).await;
    assert_eq!(code, StatusCode::OK);
    assert_eq!(
        v["schedule"]["increase"],
        json!({ "from": "2027-05-31", "previous": PRICE, "amount": 44_900_00 })
    );
    assert_eq!(transactions(&p).await, before);

    p.go_to("2027-06-30").await;
    catch_up(&p.state).await.unwrap();
    let after = transactions(&p).await;
    assert_eq!(after[..2], before);
    assert_eq!(after[2], ("2027-05-31".to_owned(), -44_900_00));
    // It is no longer news a month later, and going down is not an increase.
    p.go_to("2027-07-10").await;
    assert!(schedule(&p, &id).await["increase"].is_null());
    let (_, v) = price(&p, &id, "2027-07-31", 30_000_00).await;
    assert!(v["schedule"]["increase"].is_null());
    assert_eq!(v["prices"].as_array().unwrap().len(), 3);
    // Correcting it before it applies replaces it.
    let (_, v) = price(&p, &id, "2027-07-31", 44_900_00).await;
    assert_eq!(v["prices"].as_array().unwrap().len(), 2);
}

#[tokio::test]
async fn paying_more_can_become_the_new_price() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-15", false)).await;
    let body = with(record("2027-03-15", 41_000_00), json!({ "update_price": true }));
    // It is the first one: the price was never another, so nothing went up.
    let v = p.ok("PUT", &on(&id, "2027-03-15"), body).await;
    assert_eq!(
        (&v["schedule"]["amount"], v["prices"].as_array().unwrap().len()),
        (&json!(41_000_00), 1)
    );
    p.go_to("2027-05-15").await;
    // Answered out of order, it applies after the last one resolved.
    p.ok("PUT", &on(&id, "2027-05-15"), record("2027-05-15", 41_000_00)).await;
    let body = with(record("2027-04-15", 45_000_00), json!({ "update_price": true }));
    let v = p.ok("PUT", &on(&id, "2027-04-15"), body).await;
    assert_eq!(v["prices"][0], json!({ "from": "2027-06-15", "amount": 45_000_00 }));
    assert_eq!(v["schedule"]["increase"]["previous"], 41_000_00);
}

#[tokio::test]
async fn pausing_skips_what_falls_in_between() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-31", true)).await;
    p.go_to("2027-04-10").await;
    catch_up(&p.state).await.unwrap();
    let before = transactions(&p).await;
    let v = status(&p, &id, "paused").await;
    assert!(v["schedule"]["next"].is_null());

    p.go_to("2027-07-05").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 0);
    let v = status(&p, &id, "active").await;
    assert_eq!(transactions(&p).await, before, "resuming does not charge what was paused");
    assert_eq!(v["schedule"]["next"]["date"], "2027-07-31");
    let history: Vec<_> =
        v["history"].as_array().unwrap().iter().map(|o| o["status"].as_str().unwrap()).collect();
    assert_eq!(history, ["paused", "paused", "paused", "recorded"]);

    p.go_to("2027-07-31").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 1);
    status(&p, &id, "cancelled").await;
    p.go_to("2028-07-31").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 0);
    assert_eq!(transactions(&p).await.len(), 2);
}

#[tokio::test]
async fn what_was_owed_before_cancelling_is_still_asked() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 0).await;
    let id = add(&p, data(&bank, "2027-03-20", false)).await;
    p.go_to("2027-04-01").await;
    let v = status(&p, &id, "cancelled").await;
    assert_eq!(dates(&v["schedule"]["pending"]), ["2027-03-20"]);
    p.ok("PUT", &on(&id, "2027-03-20"), json!({ "action": "skip" })).await;
    p.go_to("2027-06-01").await;
    assert_eq!(dates(&schedule(&p, &id).await["pending"]).len(), 0);
}

#[tokio::test]
async fn editing_changes_only_what_comes_next() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let other = p.account("Other", "COP", 0).await;
    let dollars = p.account("USD", "USD", 0).await;
    let id = add(&p, data(&bank, "2027-03-31", true)).await;
    p.go_to("2027-04-10").await;
    catch_up(&p.state).await.unwrap();
    let before = transactions(&p).await;
    let path = format!("/api/schedules/{id}");
    let edit = |version: i64, changes: Value| {
        with(with(data(&bank, "2027-03-31", true), changes), json!({ "version": version }))
    };

    // The same dates keep the 31st, even though the next one is a 30.
    let v = p.ok("PUT", &path, edit(1, json!({ "name": "Cinema", "account_id": other }))).await;
    assert_eq!(v["schedule"]["next"]["date"], "2027-04-30");
    let (code, _) = p.request("PUT", &path, edit(1, json!({}))).await;
    assert_eq!(code, StatusCode::CONFLICT);
    for start in ["2027-03-31", "2027-04-09"] {
        let r = json!({ "recurrence": every(1, "week", start) });
        let (_, v) = p.request("PUT", &path, edit(2, r)).await;
        assert_eq!(v["code"], "schedule_start");
    }
    let (_, v) = p.request("PUT", &path, edit(2, json!({ "account_id": dollars }))).await;
    assert_eq!(v["code"], "schedule_currency");
    let r = json!({ "recurrence": every(2, "week", "2027-04-12"), "account_id": other });
    p.ok("PUT", &path, edit(2, r)).await;
    assert_eq!(transactions(&p).await, before);
    p.go_to("2027-04-26").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 2);
    assert_eq!(p.balance(&other).await, -2 * PRICE);
    assert_eq!(p.balance(&bank).await, 1_000_000_00 - PRICE);
}

#[tokio::test]
async fn turning_on_automatic_does_not_record_what_was_waiting() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 0).await;
    let id = add(&p, data(&bank, "2027-03-20", false)).await;
    p.go_to("2027-04-01").await;
    let d = with(data(&bank, "2027-03-20", true), json!({ "version": 1 }));
    let v = p.ok("PUT", &format!("/api/schedules/{id}"), d).await;
    assert_eq!(dates(&v["schedule"]["pending"]), ["2027-03-20"]);
    p.go_to("2027-04-20").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 1);
    assert_eq!(dates(&schedule(&p, &id).await["pending"]), ["2027-03-20"]);
}

#[tokio::test]
async fn asks_instead_of_guessing() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-20", true)).await;
    // The user had already typed it.
    let typed = with(tx("expense", &bank, PRICE, "2027-03-18"), json!({ "description": "Screen" }));
    p.ok("POST", "/api/transactions", typed.clone()).await;
    p.go_to("2027-03-20").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 0);
    let s = schedule(&p, &id).await;
    assert_eq!(s["pending"][0]["issue"], "possible_duplicate");
    assert_eq!(s["pending"][0]["candidate"]["transaction_id"], typed["id"]);
    let link = json!({ "action": "link", "transaction_id": typed["id"], "update_price": false });
    p.ok("PUT", &on(&id, "2027-03-20"), link.clone()).await;
    p.ok("PUT", &on(&id, "2027-03-20"), link.clone()).await;
    assert_eq!(p.balance(&bank).await, 1_000_000_00 - PRICE);

    // One transaction does not serve two schedules, and a linked one survives undoing it.
    let other = add(&p, with(data(&bank, "2027-03-20", false), json!({ "name": "Other" }))).await;
    let (_, v) = p.request("PUT", &on(&other, "2027-03-20"), link).await;
    assert_eq!(v["code"], "transaction_linked");
    p.ok("DELETE", &on(&id, "2027-03-20"), Value::Null).await;
    assert_eq!(transactions(&p).await.len(), 1);

    // Already reconciled beyond that day: it would change what the bank confirmed.
    let id = add(&p, with(data(&bank, "2027-04-02", true), json!({ "amount": 5_00 }))).await;
    p.go_to("2027-04-10").await;
    let balance = p.balance(&bank).await;
    p.ok(
        "POST",
        &format!("/api/accounts/{bank}/closings"),
        json!({ "date": "2027-04-05", "balance": balance, "adjust": false }),
    )
    .await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 0);
    assert_eq!(schedule(&p, &id).await["pending"][0]["issue"], "closed_period");
    assert_eq!(p.balance(&bank).await, balance);
}

#[tokio::test]
async fn an_archived_account_does_not_stop_the_others() {
    let mut p = TestApp::logged_in().await;
    let (bank, old) = (p.account("Bank", "COP", 0).await, p.account("Old", "COP", 0).await);
    let blocked = add(&p, data(&old, "2027-03-20", true)).await;
    add(&p, data(&bank, "2027-03-20", true)).await;
    let archive = json!({ "version": 1, "name": "Old", "kind": "bank", "charges_gmf": false,
        "archived": true });
    p.ok("PUT", &format!("/api/accounts/{old}"), archive).await;
    p.go_to("2027-03-20").await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 1);
    assert_eq!(schedule(&p, &blocked).await["pending"][0]["issue"], "account_archived");
}

fn reading(account: &str, date: &str, amount: i64) -> Value {
    json!({ "file": "statement.pdf", "readings": [{ "account_id": account, "product": null,
        "rows": [{ "date": date, "description": "STREAMLY.COM 8812", "amount": amount,
            "nature": null }],
        "cutoffs": [], "cards": [], "skip": [], "separate": [] }] })
}

#[tokio::test]
async fn the_statement_recognizes_what_was_recorded() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-20", true)).await;
    p.go_to("2027-04-01").await;
    catch_up(&p.state).await.unwrap();
    let r = p.ok("POST", "/api/imports/reading", reading(&bank, "2027-03-21", -PRICE)).await;
    assert_eq!(r[0]["rows"][0]["status"], "matches");
    assert_eq!(transactions(&p).await.len(), 1);
    assert!(schedule(&p, &id).await["mismatch"].is_null());
}

#[tokio::test]
async fn warns_when_the_bank_charged_more() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let id = add(&p, data(&bank, "2027-03-20", true)).await;
    p.go_to("2027-04-01").await;
    catch_up(&p.state).await.unwrap();
    p.ok("POST", "/api/imports/reading", reading(&bank, "2027-03-21", -44_900_00)).await;
    let s = schedule(&p, &id).await;
    let m = &s["mismatch"];
    assert_eq!((&m["recorded"], &m["charged"]["amount"]), (&json!(PRICE), &json!(44_900_00)));

    let link = json!({ "action": "link", "transaction_id": m["charged"]["transaction_id"],
        "update_price": true });
    let v = p.ok("PUT", &on(&id, "2027-03-20"), link).await;
    assert!(v["schedule"]["mismatch"].is_null());
    assert_eq!(v["schedule"]["next"]["amount"], 44_900_00);
    assert_eq!(p.balance(&bank).await, 1_000_000_00 - 44_900_00, "only the bank's one is left");

    // Undoing the import takes the transaction away: the date is recorded again, once.
    let imports = p.ok("GET", "/api/imports", Value::Null).await;
    let undo = format!("/api/imports/{}/undo", imports[0]["id"].as_str().unwrap());
    p.ok("POST", &undo, Value::Null).await;
    assert_eq!(catch_up(&p.state).await.unwrap(), 1);
    assert_eq!(catch_up(&p.state).await.unwrap(), 0);
    assert_eq!(p.balance(&bank).await, 1_000_000_00 - 44_900_00);
}

#[tokio::test]
async fn totals_income_and_transfers() {
    let p = TestApp::logged_in().await;
    let (bank, savings) =
        (p.account("Bank", "COP", 1_000_000_00).await, p.account("Savings", "COP", 0).await);
    let plain = |extra: Value| {
        with(data(&bank, "2027-03-15", true), json!({ "category_id": null, "subscription": false }))
            .as_object()
            .cloned()
            .map(|o| with(Value::Object(o), extra))
            .unwrap()
    };
    add(&p, data(&bank, "2027-03-20", true)).await;
    let paused = add(&p, data(&bank, "2027-03-20", true)).await;
    status(&p, &paused, "paused").await;
    add(
        &p,
        plain(json!({ "name": "Insurance", "amount": 1_200_000_00,
        "recurrence": every(1, "year", "2027-06-01") })),
    )
    .await;
    add(
        &p,
        plain(json!({ "name": "Impuesto", "amount": 900_000_00,
        "recurrence": every(1, "once", "2027-06-01") })),
    )
    .await;
    add(
        &p,
        plain(json!({ "name": "Payroll", "kind": "income", "amount": 2_000_000_00,
        "recurrence": every(1, "half_month", "2027-03-15") })),
    )
    .await;
    add(
        &p,
        plain(json!({ "name": "Savings", "kind": "transfer", "to_account_id": savings,
        "charges_gmf": true, "amount": 250_000_00 })),
    )
    .await;

    assert_eq!(p.balance(&savings).await, 250_000_00);
    assert_eq!(p.balance(&bank).await, 1_000_000_00 + 2_000_000_00 - 250_000_00 - 1_000_00);
    let v = p.ok("GET", "/api/schedules", Value::Null).await;
    let total = |group: &str| {
        let t = v["totals"].as_array().unwrap().iter().find(|t| t["group"] == group).unwrap();
        (t["count"].as_i64().unwrap(), t["monthly"].as_i64().unwrap())
    };
    assert_eq!(total("subscriptions"), (1, PRICE));
    assert_eq!(total("payments"), (1, 100_000_00));
    assert_eq!(total("income"), (1, 4_000_000_00));

    let v = p.ok("GET", "/api/calendar?from=2027-03-15&to=2027-06-01", Value::Null).await;
    // Three subscriptions, the insurance and the tax. Two payrolls are left in each month.
    assert_eq!(v["totals"][0]["to_pay"], 3 * PRICE + 1_200_000_00 + 900_000_00);
    assert_eq!(v["totals"][0]["to_receive"], 5 * 2_000_000_00_i64);
}

#[tokio::test]
async fn rejects_what_makes_no_sense() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 0).await;
    let dollars = p.account("USD", "USD", 0).await;
    let card = Uuid::now_v7().to_string();
    let c = json!({ "id": card, "name": "Visa", "kind": "card", "currency": "COP",
        "charges_gmf": false, "opening_balance": 0, "opening_date": "2027-01-01" });
    p.ok("POST", "/api/accounts", c).await;
    let cases = [
        (json!({ "name": "  " }), "name_length"),
        (json!({ "amount": 0 }), "amount_not_positive"),
        (json!({ "recurrence": every(1, "month", "2027-03-14") }), "schedule_start"),
        (json!({ "recurrence": every(0, "month", "2027-03-20") }), "invalid_recurrence"),
        (json!({ "recurrence": every(1, "month", "2027-02-30") }), "invalid_data"),
        (json!({ "category_id": "ingresos" }), "category_mismatch"),
        (json!({ "kind": "opening" }), "invalid_data"),
        (json!({ "kind": "transfer", "category_id": null }), "missing_target"),
        (
            json!({ "kind": "transfer", "category_id": null, "to_account_id": dollars }),
            "schedule_currency",
        ),
        (
            json!({ "kind": "transfer", "category_id": null, "to_account_id": card }),
            "card_payment_scheduled",
        ),
    ];
    for (change, code) in cases {
        let id = json!({ "id": Uuid::now_v7().to_string(), "amount": PRICE });
        let d = with(with(data(&bank, "2027-03-20", true), id), change);
        let (_, v) = p.request("POST", "/api/schedules", d).await;
        assert_eq!(v["code"], code);
    }
    // Deleting is only for one with nothing recorded.
    let id = add(&p, data(&bank, "2027-03-15", true)).await;
    let (_, v) = p.request("DELETE", &format!("/api/schedules/{id}?version=1"), Value::Null).await;
    assert_eq!(v["code"], "schedule_has_history");
    let id = add(&p, data(&bank, "2027-03-20", true)).await;
    p.ok("DELETE", &format!("/api/schedules/{id}?version=1"), Value::Null).await;
    let (code, _) = p.request("GET", &format!("/api/schedules/{id}"), Value::Null).await;
    assert_eq!(code, StatusCode::NOT_FOUND);
}

#[tokio::test]
async fn the_calendar_joins_schedules_and_cards() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 5_000_000_00).await;
    let card = Uuid::now_v7().to_string();
    let c = json!({ "id": card, "name": "Visa", "kind": "card", "currency": "COP",
        "charges_gmf": false, "opening_balance": 0, "opening_date": "2027-01-01" });
    p.ok("POST", "/api/accounts", c).await;
    let settings = json!({ "version": 0, "credit_limit": 5_000_000_00, "last4": "1234",
        "terms": { "cutoff_day": 10, "includes_cutoff_day": true,
            "payment": { "rule": "day_of_month", "value": 25 }, "monthly_fee": 0,
            "interest_method": "monthly", "defers_first_interest": false,
            "charges_payment_day": false, "excess": "last_installments",
            "truncates_installments": false, "alternative_percent": null },
        "rates": { "purchase": [], "advance": [], "late": [] } });
    p.ok("PUT", &format!("/api/cards/{card}"), settings).await;
    let buy = with(
        tx("expense", &card, 300_000_00, "2027-03-05"),
        json!({ "card": { "nature": "purchase", "installments": 3, "with_interest": false,
            "annual_rate": null, "target_id": null } }),
    );
    p.ok("POST", "/api/transactions", buy).await;
    add(&p, data(&card, "2027-03-20", false)).await;
    add(
        &p,
        with(
            data(&bank, "2027-03-18", false),
            json!({ "name": "Rent",
        "amount": 900_000_00 }),
        ),
    )
    .await;

    let v = p.ok("GET", "/api/calendar?from=2027-03-15&to=2027-04-30", Value::Null).await;
    let items: Vec<_> = v["items"]
        .as_array()
        .unwrap()
        .iter()
        .map(|i| {
            (
                i["date"].as_str().unwrap(),
                i["name"].as_str().unwrap(),
                i["amount"].as_i64().unwrap() / 100,
                i["estimated"].as_bool().unwrap(),
            )
        })
        .collect();
    assert_eq!(
        items,
        [
            ("2027-03-18", "Rent", 900_000, false),
            ("2027-03-20", "Streamly", 38_900, false),
            ("2027-03-25", "Visa", 100_000, false),
            ("2027-04-18", "Rent", 900_000, false),
            ("2027-04-20", "Streamly", 38_900, false),
            ("2027-04-25", "Visa", 100_000, true),
        ]
    );
    // What goes on the card is paid with the card: it is not added twice.
    assert_eq!(v["totals"][0]["to_pay"], 2 * 900_000_00 + 2 * 100_000_00);

    // What was not paid is still there after its date, from any later day.
    p.go_to("2027-04-02").await;
    let v = p.ok("GET", "/api/calendar?from=2027-04-02&to=2027-04-10", Value::Null).await;
    assert_eq!(dates(&v["overdue"]), ["2027-03-18", "2027-03-20", "2027-03-25"]);
    assert_eq!(v["totals"][0]["to_pay"], 900_000_00 + 100_000_00);
    let payment =
        with(tx("transfer", &bank, 100_000_00, "2027-04-02"), json!({ "to_account_id": card }));
    p.ok("POST", "/api/transactions", payment).await;
    let v = p.ok("GET", "/api/calendar?from=2027-04-02&to=2027-04-10", Value::Null).await;
    assert_eq!(dates(&v["overdue"]), ["2027-03-18", "2027-03-20"]);
    let (code, _) =
        p.request("GET", "/api/calendar?from=2027-04-02&to=2027-04-01", Value::Null).await;
    assert_eq!(code, StatusCode::UNPROCESSABLE_ENTITY);
}
