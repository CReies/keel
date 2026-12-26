//! Credit cards end to end. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

mod common;

use axum::http::StatusCode;
use common::*;
use serde_json::{Value, json};
use uuid::Uuid;

async fn card(p: &TestApp, name: &str) -> String {
    let id = Uuid::now_v7().to_string();
    let c = json!({ "id": id, "name": name, "kind": "card", "currency": "COP",
        "charges_gmf": false, "opening_balance": 0, "opening_date": "2027-01-01" });
    p.ok("POST", "/api/accounts", c).await;
    id
}

fn terms() -> Value {
    json!({ "cutoff_day": 10, "includes_cutoff_day": true,
        "payment": { "rule": "day_of_month", "value": 5 }, "monthly_fee": 0,
        "interest_method": "monthly", "defers_first_interest": false,
        "charges_payment_day": false, "excess": "last_installments",
        "truncates_installments": false, "alternative_percent": null })
}

fn settings(version: i64, purchase: &[&str]) -> Value {
    let rates: Vec<_> =
        purchase.iter().map(|r| json!({ "from": "2027-01-01", "annual": r })).collect();
    json!({ "version": version, "credit_limit": 5_000_000_00_i64, "last4": "1234",
        "terms": terms(), "rates": { "purchase": rates, "advance": [], "late": [] } })
}

fn buy(card: &str, amount: i64, date: &str, installments: u32, with_interest: bool) -> Value {
    with(
        tx("expense", card, amount, date),
        json!({ "description": format!("Purchase {installments}"), "card": { "nature": "purchase",
            "installments": installments, "with_interest": with_interest, "annual_rate": null,
            "target_id": null } }),
    )
}

async fn reference(p: &TestApp, with_interest: bool, rates: &[&str]) -> (String, String) {
    let (bank, id) = (p.account("Bank", "COP", 9_000_000_00).await, card(p, "Tarjeta").await);
    p.ok("PUT", &format!("/api/cards/{id}"), settings(0, rates)).await;
    p.ok("POST", "/api/transactions", buy(&id, 600_000_00, "2027-02-03", 2, with_interest)).await;
    let first = if with_interest { 311_262_00 } else { 300_000_00 };
    let payment = with(tx("transfer", &bank, first, "2027-03-01"), json!({ "to_account_id": id }));
    p.ok("POST", "/api/transactions", payment).await;
    p.ok("POST", "/api/transactions", buy(&id, 850_000_00, "2027-03-02", 1, false)).await;
    p.ok("POST", "/api/transactions", buy(&id, 1_200_000_00, "2027-03-05", 3, false)).await;
    (bank, id)
}

async fn view(p: &TestApp, id: &str) -> Value {
    p.ok("GET", &format!("/api/cards/{id}"), Value::Null).await
}

#[tokio::test]
async fn the_reference_example_is_exact() {
    let p = TestApp::logged_in().await;
    let (_, id) = reference(&p, false, &[]).await;
    let v = view(&p, &id).await;
    let bill = &v["detail"]["closed"][0]["bill"];
    assert_eq!((&bill["cutoff"], &bill["due"]), (&json!("2027-03-10"), &json!("2027-04-05")));
    assert_eq!(
        (&bill["minimum"], &bill["total"]),
        (&json!(1_550_000_00), &json!(2_350_000_00_i64))
    );
    let status = &v["summary"]["status"];
    assert_eq!(status["available"], 5_000_000_00_i64 - 2_350_000_00);
    assert_eq!(
        (&status["minimum_pending"], &status["overdue"]),
        (&json!(1_550_000_00), &json!(false))
    );
    // Two installments of 400,000 left.
    let left = &v["detail"]["purchases"][0];
    assert_eq!((&left["installments_left"], &left["installment"]), (&json!(2), &json!(400_000_00)));
    // One is charged and not paid; the last one is paid two cutoffs later.
    assert_eq!((&left["billed"], &left["ends"]), (&json!(400_000_00), &json!("2027-06-05")));
    assert_eq!(v["detail"]["purchases"][1]["ends"], "2027-04-05");
    assert_eq!(v["detail"]["next"]["minimum"], 400_000_00);
    assert_eq!(v["detail"]["later"].as_array().unwrap().len(), 1);

    // The purchases are the expense; paying the card is not.
    let s = p.ok("GET", "/api/summary?month=2027-03-01", Value::Null).await;
    assert_eq!(s["currencies"][0]["expenses"], 2_050_000_00);
}

#[tokio::test]
async fn the_reference_example_with_interest_is_exact() {
    let p = TestApp::logged_in().await;
    let (_, id) = reference(&p, true, &["25"]).await;
    let v = view(&p, &id).await;
    // The first cutoff is recorded: its interest already left in the payment.
    let costs = format!("/api/cards/{id}/statements/2027-02-10/costs");
    assert_eq!(v["detail"]["closed"][1]["unrecorded"], 11_262_00);
    let v = p.ok("POST", &costs, Value::Null).await;
    let bill = &v["detail"]["closed"][0]["bill"];
    assert_eq!(bill["breakdown"]["interest"], 5_631_00);
    assert_eq!(bill["minimum"], 1_555_631_00);
    // Once recorded, nothing is missing and repeating it adds nothing.
    assert_eq!(v["detail"]["closed"][1]["unrecorded"], 0);
    let before = p.balance(&id).await;
    p.ok("POST", &costs, Value::Null).await;
    assert_eq!(p.balance(&id).await, before);
    let list = p.ok("GET", "/api/transactions?text=corrientes", Value::Null).await;
    assert_eq!(list["transactions"][0]["entries"][0]["category_id"], "intereses");
    assert_eq!(list["transactions"][0]["card"]["nature"], "interest");
}

#[tokio::test]
async fn asks_for_a_missing_rate_and_keeps_the_history() {
    let p = TestApp::logged_in().await;
    let (_, id) = reference(&p, true, &[]).await;
    let v = view(&p, &id).await;
    assert_eq!(v["detail"]["closed"][1]["bill"]["missing_rates"], json!(["purchase"]));
    let mut d = settings(1, &["25"]);
    d["rates"]["purchase"] = json!([{ "from": "2027-01-01", "annual": "25" },
        { "from": "2027-03-01", "annual": "30,5" }]);
    let v = p.ok("PUT", &format!("/api/cards/{id}"), d.clone()).await;
    assert_eq!(v["settings"]["rates"]["purchase"][1]["annual"], "30.5");
    // The purchase from February keeps its rate.
    assert_eq!(v["detail"]["closed"][0]["bill"]["breakdown"]["interest"], 5_631_00);
    // Editing over an old version is rejected.
    let (status, e) = p.request("PUT", &format!("/api/cards/{id}"), d).await;
    assert_eq!((status, &e["code"]), (StatusCode::CONFLICT, &json!("account_changed")));
}

#[tokio::test]
async fn rejects_what_makes_no_sense() {
    let p = TestApp::logged_in().await;
    let (bank, id) = (p.account("Bank", "COP", 0).await, card(&p, "Tarjeta").await);
    let path = format!("/api/cards/{id}");
    let code = |r: (StatusCode, Value)| r.1["code"].as_str().unwrap().to_owned();
    assert_eq!(
        code(p.request("GET", &format!("/api/cards/{bank}"), Value::Null).await),
        "not_a_card"
    );
    let long = with(settings(0, &[]), json!({ "last4": "4111111111111234" }));
    assert_eq!(code(p.request("PUT", &path, long).await), "only_last_four_digits");
    let mut wrong = settings(0, &[]);
    wrong["terms"]["cutoff_day"] = json!(32);
    assert_eq!(code(p.request("PUT", &path, wrong).await), "invalid_card_terms");
    assert_eq!(code(p.request("PUT", &path, settings(0, &["mucho"])).await), "invalid_data");
    let simulation = format!("{path}/simulation?amount=100&date=2027-03-20");
    assert_eq!(code(p.request("GET", &simulation, Value::Null).await), "card_not_configured");
    // Without terms the card still appears, with what is owed.
    let list = p.ok("GET", "/api/cards", Value::Null).await;
    assert_eq!((&list[0]["status"], &list[0]["debt"]), (&Value::Null, &json!(0)));

    p.ok("PUT", &path, settings(0, &[])).await;
    let post = |d: Value| p.request("POST", "/api/transactions", d);
    assert_eq!(code(post(buy(&id, 100, "2027-03-01", 0, false)).await), "invalid_installments");
    assert_eq!(code(post(buy(&bank, 100, "2027-03-01", 2, false)).await), "not_a_card");
    let mut refund = buy(&id, -100, "2027-03-01", 1, false);
    assert_eq!(code(post(refund.clone()).await), "invalid_data");
    refund["card"]["nature"] = json!("refund");
    refund["card"]["target_id"] = json!(Uuid::now_v7().to_string());
    assert_eq!(code(post(refund).await), "purchase_not_found");
    let past = format!("{path}/simulation?amount=100&date=2027-03-01");
    assert_eq!(code(p.request("GET", &past, Value::Null).await), "payment_date_out_of_range");
}

#[tokio::test]
async fn simulates_a_payment_without_saving_it() {
    let p = TestApp::logged_in().await;
    let (_, id) = reference(&p, false, &[]).await;
    let run = async |amount: i64| {
        let path = format!("/api/cards/{id}/simulation?amount={amount}&date=2027-04-01");
        p.ok("GET", &path, Value::Null).await
    };
    let less = run(1_000_000_00).await;
    assert_eq!(less["shortfall"], 550_000_00);
    assert_eq!(less["missing_rates"], json!(["late"]));
    let more = run(1_950_000_00).await;
    assert_eq!((&more["shortfall"], &more["prepaid"]), (&json!(0), &json!(400_000_00)));
    assert_eq!((&more["cutoffs_left"], &more["cutoffs_left_with_minimum"]), (&json!(1), &json!(2)));
    assert_eq!(p.balance(&id).await, -2_350_000_00);
}

#[tokio::test]
async fn a_statement_typed_by_hand_rules_over_the_calculation() {
    let p = TestApp::logged_in().await;
    let (_, id) = reference(&p, false, &[]).await;
    let path = format!("/api/cards/{id}/statements/2027-03-12");
    let d = json!({ "due": "2027-04-08", "minimum": 1_552_000_00, "total": 2_352_000_00_i64,
        "interest": 2_000_00, "late_interest": 0 });
    let v = p.ok("PUT", &path, d.clone()).await;
    let closed = &v["detail"]["closed"][0];
    // It replaces the calculated cutoff of the 10th and keeps both figures.
    assert_eq!(v["detail"]["closed"].as_array().unwrap().len(), 2);
    assert_eq!(closed["bill"]["minimum"], 1_550_000_00);
    assert_eq!(
        (&closed["real"]["minimum"], &closed["unrecorded"]),
        (&json!(1_552_000_00), &json!(2_000_00))
    );
    assert_eq!(v["summary"]["status"]["minimum_pending"], 1_552_000_00);
    assert_eq!(v["summary"]["status"]["due"], "2027-04-08");
    p.ok("POST", &format!("{path}/costs"), Value::Null).await;
    assert_eq!(p.balance(&id).await, -2_352_000_00);

    let wrong = with(d.clone(), json!({ "due": "2027-03-01" }));
    assert_eq!(p.request("PUT", &path, wrong).await.1["code"], "invalid_statement");
    let future = format!("/api/cards/{id}/statements/2027-04-10");
    assert_eq!(p.request("PUT", &future, d).await.1["code"], "future_statement");
    let v = p.ok("DELETE", &path, Value::Null).await;
    assert_eq!(v["detail"]["closed"][0]["real"], Value::Null);
    assert_eq!(p.request("DELETE", &path, Value::Null).await.0, StatusCode::NOT_FOUND);
}

/// Two statements in a row: the purchase in installments appears in both.
const JANUARY: &str = "Extracto de tarjeta de crédito app de Rappi
Número de tarjeta Física 2222
Desde 31 dic 2026 10 feb 2027
Hasta 30 ene 2027 *
Cupo total: $3.000.000,00
Pago total $140.600,00
Saldo periodo anterior $0,00
+ Consumos del mes $140.000,00
+ Intereses corrientes $600,00
+ Intereses corrientes del mes $600,00
Pago mínimo $80.600,00
Virtual 2027-01-19 FURNITURE $90.000,00 $30.000,00 1 de 3 $60.000,00 1,6667% 21,94%
Fisica 2027-01-20 MERCADO $50.000,00 $50.000,00 1 de 1 $0,00 0,0000% 0,00%";

const FEBRUARY: &str = "Extracto de tarjeta de crédito app de Rappi
Número de tarjeta Física 2222
Desde 31 ene 2027 10 mar 2027
Hasta 27 feb 2027 *
Cupo total: $3.000.000,00
Pago total $80.900,00
Saldo periodo anterior $140.600,00
+ Consumos del mes $25.000,00
+ Intereses corrientes $900,00
+ Intereses corrientes del mes $900,00
Pago mínimo $50.900,00
Virtual 2027-01-19 FURNITURE $90.000,00 $30.000,00 2 de 3 $30.000,00 1,6667% 21,94%
- 2027-02-03 PAGOS POR PSE $-80.600,00 N/A N/A N/A 0% 0,00%
- 2027-02-10 DEVOLUCION $-5.000,00 N/A N/A N/A 0% 0,00%
Fisica 2027-02-12 CAFE $25.000,00 $20.000,00 1 de 1 $0,00 0,0000% 0,00%";

/// What the web sends after reading the files.
async fn reading(p: &TestApp, account: &str, texts: &[&str]) -> Value {
    let files: Vec<_> = texts
        .iter()
        .map(|t| json!({ "file": "x.pdf", "lines": t.lines().collect::<Vec<_>>() }))
        .collect();
    let parsed = p.ok("POST", "/api/imports/statements", json!(files)).await;
    let product = &parsed["products"][0];
    let statements = product["statements"].as_array().unwrap();
    assert!(statements.iter().all(|s| s["unexplained"] == 0), "{statements:?}");
    let rows: Vec<_> = statements.iter().flat_map(|s| s["rows"].as_array().unwrap()).collect();
    let cards: Vec<_> = statements.iter().map(|s| &s["card"]).collect();
    let cutoffs: Vec<_> = statements
        .iter()
        .map(|s| json!({ "to": s["to"], "balance": s["final_balance"] }))
        .collect();
    json!({ "file": "x.pdf", "readings": [{ "account_id": account, "product": product["product"],
        "rows": rows, "cutoffs": cutoffs, "cards": cards }] })
}

fn statuses(v: &Value) -> Vec<&str> {
    v[0]["rows"].as_array().unwrap().iter().map(|f| f["status"].as_str().unwrap()).collect()
}

#[tokio::test]
async fn imports_the_rows_of_a_card_once() {
    let p = TestApp::logged_in().await;
    let id = card(&p, "Tarjeta").await;
    let d = reading(&p, &id, &[FEBRUARY, JANUARY]).await;
    let v = p.ok("POST", "/api/imports/reading/preview", d.clone()).await;
    assert_eq!(statuses(&v), ["new"; 7]);
    // The preview leaves nothing behind.
    assert_eq!(view(&p, &id).await["settings"], Value::Null);
    let v = p.ok("POST", "/api/imports/reading", d.clone()).await;
    let comparisons = v[0]["comparisons"].as_array().unwrap();
    assert!(comparisons.iter().all(|c| c["bank"] == c["keel"]), "{comparisons:?}");
    assert_eq!(p.balance(&id).await, -80_900_00);

    let v = view(&p, &id).await;
    let s = &v["settings"];
    assert_eq!((&s["last4"], &s["credit_limit"]), (&json!("2222"), &json!(3_000_000_00_i64)));
    let closed = v["detail"]["closed"].as_array().unwrap();
    assert_eq!(closed.len(), 2);
    for c in closed {
        // 12 days of interest in January; 4 days on 90,000 and 24 on 60,000 in February.
        assert!(c["real"]["imported"].as_bool().unwrap());
        assert_eq!(
            c["bill"]["total"].as_i64().unwrap() / 100_00,
            c["real"]["total"].as_i64().unwrap() / 100_00
        );
    }
    assert_eq!(closed[1]["real"]["minimum"], 80_600_00);
    // Both statements talk about the same purchase.
    let purchases = v["detail"]["purchases"].as_array().unwrap();
    assert_eq!(purchases.len(), 2);
    assert_eq!(
        (&purchases[0]["description"], &purchases[0]["installments_left"]),
        (&json!("FURNITURE"), &json!(1))
    );

    // Spending counts purchases, interest and the refund, never the payment.
    let s = p.ok("GET", "/api/summary?month=2027-02-01", Value::Null).await;
    assert_eq!(s["currencies"][0]["expenses"], 25_000_00 + 900_00 - 5_000_00);
    assert_eq!(s["currencies"][0]["income"], 0);

    let v = p.ok("POST", "/api/imports/reading", d).await;
    assert_eq!(statuses(&v), ["already_imported"; 7]);
    assert_eq!(p.balance(&id).await, -80_900_00);
    let path = format!("/api/cards/{id}/statements/2027-02-27");
    assert_eq!(p.request("DELETE", &path, Value::Null).await.1["code"], "statement_imported");
}

#[tokio::test]
async fn a_purchase_in_installments_is_never_hidden() {
    // Its transaction has another date than the one the bank gives it: the next statement does not
    // find it by its date.
    let p = TestApp::logged_in().await;
    let id = card(&p, "Tarjeta").await;
    p.ok("POST", "/api/imports/reading", reading(&p, &id, &[JANUARY]).await).await;
    let t = p.ok("GET", "/api/transactions?text=furniture", Value::Null).await;
    let t = &t["transactions"][0];
    let path = format!("/api/transactions/{}", t["id"].as_str().unwrap());
    let edit = with(
        tx("expense", &id, 90_000_00, "2027-01-28"),
        json!({ "id": t["id"], "version": t["version"], "description": "New sofa" }),
    );
    p.ok("PUT", &path, edit).await;
    p.ok("POST", "/api/imports/reading", reading(&p, &id, &[FEBRUARY]).await).await;
    let v = view(&p, &id).await;
    let sofa = &v["detail"]["purchases"][0];
    assert_eq!((&sofa["transaction_id"], &sofa["description"]), (&t["id"], &json!("New sofa")));
    assert_eq!(
        (&sofa["installments"], &sofa["installments_left"], &sofa["installment"]),
        (&json!(3), &json!(1), &json!(30_000_00))
    );
    assert!(sofa["interest"].as_i64().unwrap() > 0);
    assert_eq!(v["summary"]["debt"], 80_900_00);

    // Without any transaction, it says what the statement says.
    let p = TestApp::logged_in().await;
    let id = card(&p, "Tarjeta").await;
    p.ok("POST", "/api/imports/reading", reading(&p, &id, &[FEBRUARY]).await).await;
    let v = view(&p, &id).await;
    let list = v["detail"]["purchases"].as_array().unwrap();
    let found = list.iter().find(|x| x["description"] == "FURNITURE").unwrap();
    assert_eq!((&found["installments_left"], &found["billed"]), (&json!(1), &json!(30_000_00)));
}

#[tokio::test]
async fn undoing_an_import_leaves_the_card_as_it_was() {
    let p = TestApp::logged_in().await;
    let id = card(&p, "Tarjeta").await;
    // Recorded by hand before: it is recognized, and stays when undoing.
    let mine = buy(&id, 90_000_00, "2027-01-18", 6, false);
    p.ok("POST", "/api/transactions", mine.clone()).await;
    let d = reading(&p, &id, &[JANUARY]).await;
    let v = p.ok("POST", "/api/imports/reading", d).await;
    assert_eq!(statuses(&v), ["matches", "new", "new"]);
    let purchases = view(&p, &id).await["detail"]["purchases"].clone();
    // The bank says three installments, whatever was written.
    assert_eq!(purchases[0]["installments"], 3);
    let list = p.ok("GET", "/api/imports", Value::Null).await;
    let undo = format!("/api/imports/{}/undo", list[0]["id"].as_str().unwrap());
    p.ok("POST", &undo, Value::Null).await;
    assert_eq!(p.balance(&id).await, -90_000_00);
    let v = view(&p, &id).await;
    assert_eq!(v["settings"], Value::Null);
    let t = p.ok("GET", "/api/transactions?kind=expense", Value::Null).await;
    assert_eq!(t["transactions"][0]["card"]["installments"], 6);
}

#[tokio::test]
async fn a_payment_joins_its_other_half_in_any_order() {
    for card_first in [true, false] {
        let p = TestApp::logged_in().await;
        let (bank, id) = (p.account("Bank", "COP", 500_000_00).await, card(&p, "Tarjeta").await);
        let from_card = reading(&p, &id, &[JANUARY, FEBRUARY]).await;
        let from_bank = json!({ "file": "bank.csv", "readings": [{ "account_id": bank,
            "product": null, "cutoffs": [], "rows": [
                { "date": "2027-02-02", "amount": -80_600_00, "description": "PAGO TARJETA" },
                // Same value as a purchase on the card, which is not a transfer.
                { "date": "2027-02-13", "amount": 25_000_00, "description": "RECIBISTE DE ALICE" }
            ] }] });
        let order = if card_first { [&from_card, &from_bank] } else { [&from_bank, &from_card] };
        for d in order {
            p.ok("POST", "/api/imports/reading", d.clone()).await;
        }
        let l = p.ok("GET", "/api/transactions?kind=transfer", Value::Null).await;
        let l = l["transactions"].as_array().unwrap();
        assert_eq!(l.len(), 1, "card first: {card_first}");
        assert_eq!(
            (&l[0]["date"], &l[0]["entries"][1]["account_id"]),
            (&json!("2027-02-02"), &json!(id))
        );
        assert_eq!(p.balance(&id).await, -80_900_00);
        assert_eq!(p.balance(&bank).await, 500_000_00 - 80_600_00 + 25_000_00);
        let v = view(&p, &id).await;
        assert_eq!(v["summary"]["status"]["minimum_pending"], 50_900_00);

        // Undoing the second import separates them again.
        let list = p.ok("GET", "/api/imports", Value::Null).await;
        let ids: Vec<_> =
            list.as_array().unwrap().iter().map(|i| i["id"].as_str().unwrap().to_owned()).collect();
        for i in ids {
            p.ok("POST", &format!("/api/imports/{i}/undo"), Value::Null).await;
        }
        assert_eq!((p.balance(&id).await, p.balance(&bank).await), (0, 500_000_00));
    }
}

#[tokio::test]
async fn editing_keeps_the_installments_unless_they_change() {
    let p = TestApp::logged_in().await;
    let id = card(&p, "Tarjeta").await;
    let mut d = buy(&id, 90_000_00, "2027-03-01", 6, false);
    let t = p.ok("POST", "/api/transactions", d.clone()).await;
    let path = format!("/api/transactions/{}", t["id"].as_str().unwrap());
    let card = d.as_object_mut().unwrap().remove("card").unwrap();
    let t =
        p.ok("PUT", &path, with(d.clone(), json!({ "version": 1, "description": "Other" }))).await;
    assert_eq!(t["card"]["installments"], 6);
    let twelve = with(card, json!({ "installments": 12 }));
    let t = p.ok("PUT", &path, with(d, json!({ "version": 2, "card": twelve }))).await;
    assert_eq!(t["card"]["installments"], 12);
}
