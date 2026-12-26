//! The JSON that is already kept in the databases of the people. It cannot change, not even the
//! order of its fields: a new version has to read it, and recognize a request that is repeated.
//! All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

mod common;

use common::*;
use keel_application::transactions::TransactionInput;
use keel_infrastructure::error::ErrorCode;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

const PLAIN: &str = r#"{"id":"01900000-0000-7000-8000-000000000001","date":"2027-03-02","kind":"expense","account_id":"BANK","to_account_id":null,"amount":4500000,"to_amount":null,"category_id":"mercado","description":"Café","note":"","tags":["casa"],"charges_gmf":true}"#;

const FULL: &str = r#"{"id":"01900000-0000-7000-8000-000000000002","date":"2027-03-02","kind":"transfer","account_id":"a","to_account_id":"b","amount":200,"to_amount":100,"category_id":null,"description":"","note":"n","tags":[],"charges_gmf":false,"splits":[{"category_id":"c","amount":150},{"category_id":null,"amount":50}],"to_date":"2027-03-05","card":{"nature":"purchase","installments":3,"with_interest":true,"annual_rate":"25.5","target_id":"t"}}"#;

const TERMS: &str = r#"{"cutoff_day":10,"includes_cutoff_day":true,"payment":{"rule":"days_after","value":12},"monthly_fee":500,"interest_method":"daily","defers_first_interest":false,"charges_payment_day":true,"excess":"oldest_purchase","truncates_installments":false,"alternative_percent":30}"#;

const CDT: &str = r#"{"principal":100000000,"annual":"10.25","opened":"2027-01-10","maturity":"2027-07-10","day_count":"360","payout":"maturity","withholding":"4"}"#;

const RECURRENCE: &str =
    r#"{"start":"2027-04-30","unit":"month","every":2,"month_end":true,"until":"2028-04-30"}"#;

const CSV: &str = r#"{"separator":";","skip":1,"date":0,"description":1,"amount":{"layout":"single","column":2,"invert":true},"balance":null,"date_format":"dmy","decimal":"comma"}"#;

const LOOK: &str = r##"{"mine":{"value":{"theme":"keel","name":"Mine","accent":"#39ff14","paper":"sand"},"at":1805122800000},"old":{"value":null,"at":1805122800000}}"##;

/// The first statement, in which the bank counts a purchase that goes on in the next one.
const STATEMENT: &str = "Extracto de tarjeta de crédito app de Rappi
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

const LINES: [&str; 3] = [
    r#"{"date":"2027-01-19","description":"FURNITURE","amount":-9000000,"nature":"purchase","is_new":true,"billed":3000000,"remaining":6000000,"installment":1,"installments":3,"monthly_rate":"1.6667"}"#,
    r#"{"date":"2027-01-20","description":"MERCADO","amount":-5000000,"nature":"purchase","is_new":true,"billed":5000000,"remaining":0,"installment":1,"installments":1,"monthly_rate":"0"}"#,
    r#"{"date":"2027-01-30","description":"Intereses corrientes","amount":-60000,"nature":"interest","is_new":true,"billed":60000,"remaining":0,"installment":1,"installments":1,"monthly_rate":null}"#,
];

/// It sorts the fields by name: what is stored has the order of the type, not of the request.
fn value(text: &str) -> Value {
    serde_json::from_str(text).unwrap()
}

async fn stored(p: &TestApp, sql: &'static str) -> Vec<String> {
    p.db.read(move |c| {
        let mut s = c.prepare(sql)?;
        Ok(s.query_map([], |f| f.get(0))?.collect::<Result<_, _>>()?)
    })
    .await
    .unwrap()
}

#[test]
fn a_transaction_and_a_failure_are_written_as_always() {
    for text in [PLAIN, FULL] {
        let d: TransactionInput = serde_json::from_str(text).unwrap();
        assert_eq!(serde_json::to_string(&d).unwrap(), text);
    }
    let failure = ErrorCode::TooManyAttempts { seconds: 3 };
    let text = serde_json::to_string(&failure).unwrap();
    assert_eq!(text, r#"{"code":"too_many_attempts","seconds":3}"#);
    let text = serde_json::to_string(&ErrorCode::AssistantNoCredit).unwrap();
    assert_eq!(text, r#"{"code":"assistant_no_credit"}"#);
}

#[tokio::test]
async fn a_request_leaves_the_same_fingerprint() {
    let p = TestApp::logged_in().await;
    let text = PLAIN.replace("BANK", &p.account("North Bank", "COP", 100_000_00).await);
    p.ok("POST", "/api/transactions", value(&text)).await;
    let sql = "SELECT request_fingerprint FROM transactions WHERE kind = 'expense'";
    assert_eq!(stored(&p, sql).await, [hex::encode(Sha256::digest(&text))]);
}

#[tokio::test]
async fn the_terms_and_the_options_are_written_as_always() {
    let p = TestApp::logged_in().await;
    let bank = p.account("North Bank", "COP", 100_000_00).await;
    let card = uuid::Uuid::now_v7().to_string();
    let account = json!({ "id": card, "name": "Card", "kind": "card", "currency": "COP",
        "charges_gmf": false, "opening_balance": 0, "opening_date": "2027-01-01" });
    p.ok("POST", "/api/accounts", account).await;
    let d = json!({ "version": 0, "credit_limit": 5_000_000_00_i64, "last4": "1234",
        "terms": value(TERMS), "rates": { "purchase": [], "advance": [], "late": [] } });
    p.ok("PUT", &format!("/api/cards/{card}"), d).await;
    assert_eq!(stored(&p, "SELECT terms FROM cards").await, [TERMS]);

    let id = uuid::Uuid::now_v7().to_string();
    let place = uuid::Uuid::now_v7().to_string();
    let d = json!({ "id": id, "place": { "account_id": place, "name": "CDT" }, "name": "CDT",
        "terms": value(CDT), "funding": null });
    p.ok("POST", "/api/cdts", d).await;
    assert_eq!(stored(&p, "SELECT terms FROM cdts").await, [CDT]);

    let id = uuid::Uuid::now_v7().to_string();
    let d = json!({ "id": id, "amount": 100, "name": "Streamly", "kind": "expense",
        "account_id": bank, "to_account_id": null, "category_id": null, "charges_gmf": false,
        "subscription": false, "automatic": false, "recurrence": value(RECURRENCE) });
    p.ok("POST", "/api/schedules", d).await;
    assert_eq!(stored(&p, "SELECT recurrence FROM schedules").await, [RECURRENCE]);

    let d = json!({ "headers": ["Date", "Detail", "Amount"], "options": value(CSV) });
    p.ok("PUT", "/api/csv-templates/bank", d).await;
    assert_eq!(stored(&p, "SELECT options FROM csv_templates").await, [CSV]);

    let mine = json!({ "theme": "keel", "name": "Mine", "accent": "#39ff14", "paper": "sand" });
    let changes = json!([{ "key": "mine", "value": mine, "ago": 0 },
        { "key": "old", "value": null, "ago": 0 }]);
    p.ok("PUT", "/api/look", json!({ "changes": changes })).await;
    assert_eq!(stored(&p, "SELECT value FROM settings WHERE key = 'look'").await, [LOOK]);
}

#[tokio::test]
async fn the_lines_of_a_statement_are_written_as_always() {
    let p = TestApp::logged_in().await;
    let id = uuid::Uuid::now_v7().to_string();
    let account = json!({ "id": id, "name": "Card", "kind": "card", "currency": "COP",
        "charges_gmf": false, "opening_balance": 0, "opening_date": "2027-01-01" });
    p.ok("POST", "/api/accounts", account).await;
    let file = json!([{ "file": "x.pdf", "lines": STATEMENT.lines().collect::<Vec<_>>() }]);
    let parsed = p.ok("POST", "/api/imports/statements", file).await;
    let (product, s) = (&parsed["products"][0]["product"], &parsed["products"][0]["statements"][0]);
    let reading = json!({ "account_id": id, "product": product, "rows": s["rows"],
        "cutoffs": [{ "to": s["to"], "balance": s["final_balance"] }], "cards": [s["card"]] });
    let d = json!({ "file": "x.pdf", "readings": [reading] });
    p.ok("POST", "/api/imports/reading", d).await;
    assert_eq!(stored(&p, "SELECT line FROM card_lines ORDER BY position").await, LINES);
}
