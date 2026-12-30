//! Import, reconciliation and backups end to end. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::StatusCode;
use common::bank;
use common::*;
use http_body_util::BodyExt;
use keel_infrastructure::{backups, clock::Clock, config::Config};
use rusqlite::Connection;
use serde_json::{Value, json};
use std::io::{Cursor, Write};
use tower::ServiceExt;

/// The Actual tables that are read, shaped like its views.
const SCHEMA: &str = "
CREATE TABLE accounts (id TEXT, name TEXT, offbudget INT, sort_order REAL, tombstone INT DEFAULT 0);
CREATE TABLE category_groups (id TEXT, name TEXT);
CREATE TABLE categories (id TEXT, name TEXT, cat_group TEXT, is_income INT, tombstone INT DEFAULT 0);
CREATE TABLE v_payees (id TEXT, name TEXT);
CREATE TABLE v_transactions (id TEXT, account TEXT, category TEXT, amount INT, payee TEXT,
  imported_payee TEXT, notes TEXT, date INT, transfer_id TEXT, cleared INT,
  starting_balance_flag INT, is_child INT DEFAULT 0, parent_id TEXT, sort_order REAL);
INSERT INTO accounts VALUES ('n','Demo',0,1,0),('b','First Bank',0,2,0),('t','Tarjeta One',0,3,0),
  ('f','Fondo',1,4,0),('x','Deleted',0,5,1);
INSERT INTO category_groups VALUES ('g','Daily costs'),('i','Income');
INSERT INTO categories VALUES ('merc','Mercado','g',0,0),('ferr','Hardware','g',0,0),
  ('sal','Salary','i',1,0);
INSERT INTO v_payees VALUES ('p1','Alpha Store'),('p2','Beta Company');
INSERT INTO v_transactions (id,account,category,amount,payee,notes,date,transfer_id,cleared,starting_balance_flag,is_child,parent_id,sort_order) VALUES
  ('ini','b',NULL,10000000,NULL,NULL,20270101,NULL,1,1,0,NULL,0),
  ('sue','b','sal',300000000,'p2',NULL,20270105,NULL,1,0,0,NULL,1),
  ('div','b',NULL,-5000000,'p1','Big purchase',20270110,NULL,1,0,0,NULL,2),
  ('d1','b','merc',-3000000,'p1',NULL,20270110,NULL,1,0,1,'div',3),
  ('d2','b','ferr',-2000000,'p1','Screws',20270110,NULL,1,0,1,'div',4),
  ('dev','b','merc',400000,'p1','Devolución',20270111,NULL,1,0,0,NULL,5),
  ('ta','b',NULL,-20000000,NULL,'Move',20270112,'tb',1,0,0,NULL,6),
  ('tb','n',NULL,20000000,NULL,'Move',20270113,'ta',1,0,0,NULL,7),
  ('ng','n','merc',-1500000,'p1',NULL,20270115,NULL,1,0,0,NULL,8),
  ('sob','n',NULL,-700000,NULL,'Missing from the statement',20270116,NULL,0,0,0,NULL,9),
  ('cero','n',NULL,0,NULL,'Nada',20270117,NULL,1,0,0,NULL,10),
  ('com','t','merc',-8000000,'p1',NULL,20270118,NULL,1,0,0,NULL,11),
  ('pa','b',NULL,-8000000,NULL,NULL,20270125,'pb',1,0,0,NULL,12),
  ('pb','t',NULL,8000000,NULL,NULL,20270125,'pa',1,0,0,NULL,13),
  ('feb','n',NULL,-900000,NULL,'February',20270205,NULL,1,0,0,NULL,14),
  ('fon','f',NULL,5000000,NULL,'Valuation',20270228,NULL,1,0,0,NULL,15);";

fn actual_zip() -> Vec<u8> {
    zip_of("", 0)
}

/// With more SQL in its database, and more files next to it.
fn zip_of(sql: &str, others: usize) -> Vec<u8> {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("db.sqlite");
    Connection::open(&path).unwrap().execute_batch(&format!("{SCHEMA}{sql}")).unwrap();
    let mut z = zip::ZipWriter::new(Cursor::new(vec![]));
    let uncompressed =
        zip::write::SimpleFileOptions::default().compression_method(zip::CompressionMethod::Stored);
    z.start_file("db.sqlite", uncompressed).unwrap();
    z.write_all(&std::fs::read(path).unwrap()).unwrap();
    (0..others).for_each(|i| z.start_file(format!("{i}"), uncompressed).unwrap());
    z.finish().unwrap().into_inner()
}

fn statement() -> Value {
    json!({ "product": "demo", "from": "2027-01-01", "to": "2027-01-31", "opening_balance": 0,
        "account": { "final_balance": 181_000_00, "rows": [
            bank::row("2027-01-20", "PAGO UTILITY", -4_000_00),
            bank::row("2027-01-15", "COMPRA ALPHA STORE", -15_000_00),
            bank::row("2027-01-13", "RECIBISTE DE FIRST BANK", 200_000_00) ] } })
}

async fn read_statement(p: &TestApp) -> Value {
    let texts = json!([
        bank::file("enero.pdf", &statement()),
        bank::file("enero (1).pdf", &statement()),
        { "file": "other.pdf", "lines": ["Receipt"] }
    ]);
    p.ok("POST", "/api/imports/statements", texts).await
}

async fn actual(p: &TestApp, path: &str, options: &Value) -> (StatusCode, Value) {
    let path = format!("/api/imports/actual{path}");
    let r = p.app.clone().oneshot(form(&path, &p.cookie, &actual_zip(), options)).await.unwrap();
    let status = r.status();
    let data = r.into_body().collect().await.unwrap().to_bytes();
    (status, serde_json::from_slice(&data).unwrap())
}

async fn accounts(p: &TestApp) -> Vec<(String, i64)> {
    let v = p.ok("GET", "/api/accounts", Value::Null).await;
    v.as_array()
        .unwrap()
        .iter()
        .map(|c| (c["name"].as_str().unwrap().into(), c["balance"].as_i64().unwrap()))
        .collect()
}

async fn id_of(p: &TestApp, name: &str) -> String {
    let v = p.ok("GET", "/api/accounts", Value::Null).await;
    let c = v.as_array().unwrap().iter().find(|c| c["name"] == name).unwrap().clone();
    c["id"].as_str().unwrap().into()
}

async fn count(p: &TestApp) -> usize {
    let v = p.ok("GET", "/api/transactions?limit=200", Value::Null).await;
    v["transactions"].as_array().unwrap().len()
}

fn account<'a>(v: &'a Value, name: &str) -> &'a Value {
    v["accounts"].as_array().unwrap().iter().find(|c| c["name"] == name).unwrap()
}

#[tokio::test]
async fn imports_actual_up_to_where_statements_reach() {
    let p = TestApp::with_bank().await;
    let parsed = read_statement(&p).await;
    assert_eq!(parsed["unread"], json!(["other.pdf"]));
    let demo = &parsed["products"][0];
    assert_eq!((demo["duplicates"].as_u64(), demo["account_id"].is_null()), (Some(1), true));
    let options = json!({ "statements": demo["statements"], "accounts": [] });

    // The preview shows the result and saves nothing.
    let (_, v) = actual(&p, "/preview", &options).await;
    assert_eq!(accounts(&p).await, []);
    let n = account(&v, "Demo");
    assert_eq!(
        n["comparisons"],
        json!([{ "to": "2027-01-31", "bank": 18_100_000, "keel": 18_100_000 }])
    );
    assert_eq!(n["actual_only"][0]["description"], "Missing from the statement");
    assert_eq!(n["statement_only"][0]["amount"], -400_000);
    assert_eq!(n["after"], 1);
    assert_eq!(v["new_categories"], json!(["Hardware", "Salary"]));
    // Everything in the fund is after the cutoff.
    assert_eq!(account(&v, "Fondo")["target"]["target"]["action"], "skip");

    let (_, done) = actual(&p, "", &options).await;
    assert_eq!(done["created"], 8);
    let mut balances = accounts(&p).await;
    balances.sort();
    assert_eq!(balances[0], ("Demo".into(), 18_100_000));
    assert_eq!(balances[2], ("Tarjeta One".into(), 0));
    // 100.000 + 3.000.000 − 50.000 + 4.000 − 200.000 − 80.000
    assert_eq!(balances[1], ("First Bank".into(), 277_400_000));

    // Repeating it does not duplicate.
    let before = count(&p).await;
    let (_, other) = actual(&p, "", &options).await;
    assert_eq!((other["created"].as_u64(), other["already_imported"].as_u64()), (Some(0), Some(7)));
    assert_eq!(count(&p).await, before);
}

#[tokio::test]
async fn a_card_payment_finds_the_money_that_left_the_bank() {
    let p = TestApp::with_bank().await;
    let line = json!({ "is_new": true, "billed": 0, "remaining": 0, "installment": 1,
        "installments": 1, "monthly_rate": null });
    let of = |row: Value, nature: &str| with(with(row, line.clone()), json!({ "nature": nature }));
    let texts = [
        json!({ "product": "demo_card", "from": "2027-08-21", "to": "2027-09-19",
            "card": { "due": "2027-10-13", "minimum": 150_000_00, "total": 150_000_00, "lines": [
                of(bank::row("2027-09-12", "Shop", -150_000_00), "purchase"),
                of(bank::row("2027-08-28", "Pago", 90_000_00), "payment") ] } }),
        json!({ "product": "demo", "from": "2027-08-01", "to": "2027-08-31",
            "opening_balance": 100_000_00, "account": { "final_balance": 10_000_00,
                "rows": [bank::row("2027-08-28", "PAGO PSE", -90_000_00)] } }),
    ];
    let texts: Vec<_> = texts.iter().map(|s| bank::file("x.pdf", s)).collect();
    let parsed = p.ok("POST", "/api/imports/statements", json!(texts)).await;
    assert_eq!(parsed["unread"], json!([]));
    let statements: Vec<_> = parsed["products"]
        .as_array()
        .unwrap()
        .iter()
        .flat_map(|x| x["statements"].as_array().unwrap().clone())
        .collect();
    // In Actual the card comes before the bank.
    let target = |key: &str, product: &str, kind: &str| {
        json!({ "key": key, "product": product, "to": null,
                "target": { "action": "create", "name": product, "kind": kind } })
    };
    let accounts = [target("n", "demo_card", "card"), target("t", "demo", "wallet")];
    let options = json!({ "statements": statements, "accounts": accounts });
    let (status, v) = actual(&p, "", &options).await;
    assert_eq!(status, StatusCode::OK, "{v}");
    let v = p.ok("GET", "/api/transactions?from=2027-08-28&to=2027-08-28", Value::Null).await;
    let kinds: Vec<_> = v["transactions"].as_array().unwrap().iter().map(|t| &t["kind"]).collect();
    assert_eq!(kinds, ["transfer"]);
}

#[tokio::test]
async fn keeps_splits_refunds_and_dates_of_each_side() {
    let p = TestApp::logged_in().await;
    actual(&p, "", &json!({ "statements": [], "accounts": [] })).await;
    let v = p.ok("GET", "/api/transactions?limit=200", Value::Null).await;
    let l = v["transactions"].as_array().unwrap();
    let divided = l.iter().find(|m| m["note"] == "Big purchase").unwrap();
    assert_eq!(divided["entries"].as_array().unwrap().len(), 2);
    let transfer = l.iter().find(|m| m["description"] == "Move").unwrap();
    assert_eq!((&transfer["kind"], &transfer["date"]), (&json!("transfer"), &json!("2027-01-12")));
    assert_eq!(transfer["entries"][1]["date"], "2027-01-13");
    // The refund subtracts from the expense instead of counting as income.
    let r = p.ok("GET", "/api/summary?month=2027-01-01", Value::Null).await;
    assert_eq!(r["currencies"][0]["income"], 300_000_000);
    assert_eq!(
        r["currencies"][0]["expenses"],
        5_000_000 - 400_000 + 1_500_000 + 700_000 + 8_000_000
    );
    assert_eq!(accounts(&p).await.iter().find(|c| c.0 == "Fondo").unwrap().1, 5_000_000);
}

#[tokio::test]
async fn undo_leaves_everything_as_it_was() {
    let p = TestApp::with_bank().await;
    let mine = p.account("Cash box", "COP", 5_000).await;
    p.ok("POST", "/api/transactions", tx("expense", &mine, 1_000, "2027-01-15")).await;
    let categories = p.ok("GET", "/api/categories", Value::Null).await;
    let demo = read_statement(&p).await["products"][0]["statements"].clone();
    actual(&p, "", &json!({ "statements": demo, "accounts": [] })).await;

    let list = p.ok("GET", "/api/imports", Value::Null).await;
    assert_eq!(list[0]["transactions"], 8);
    let path = format!("/api/imports/{}/undo", list[0]["id"].as_str().unwrap());
    let r = p.ok("POST", &path, Value::Null).await;
    assert_eq!((r["deleted"].as_u64(), &r["kept"]), (Some(8), &json!([])));
    assert_eq!(accounts(&p).await, [("Cash box".into(), 4_000)]);
    assert_eq!(p.ok("GET", "/api/categories", Value::Null).await, categories);
    assert_eq!(p.request("POST", &path, Value::Null).await.0, StatusCode::NOT_FOUND);

    // And it can be imported again.
    let (_, v) = actual(&p, "", &json!({ "statements": [], "accounts": [] })).await;
    assert!(v["created"].as_u64().unwrap() > 8);
}

#[tokio::test]
async fn undo_keeps_the_account_the_user_already_used() {
    let p = TestApp::logged_in().await;
    actual(&p, "", &json!({ "statements": [], "accounts": [] })).await;
    let id = id_of(&p, "Demo").await;
    p.ok("POST", "/api/transactions", tx("expense", &id, 1_000, "2027-03-01")).await;
    let list = p.ok("GET", "/api/imports", Value::Null).await;
    let path = format!("/api/imports/{}/undo", list[0]["id"].as_str().unwrap());
    assert_eq!(p.ok("POST", &path, Value::Null).await["kept"], json!(["Demo"]));
    assert_eq!(accounts(&p).await, [("Demo".into(), -1_000)]);
}

fn reading(account: &str, rows: Value, cutoffs: Value) -> Value {
    json!({ "file": "enero.csv", "readings": [{ "account_id": account, "product": null,
        "rows": rows, "cutoffs": cutoffs }] })
}

fn row(date: &str, amount: i64, description: &str) -> Value {
    json!({ "date": date, "amount": amount, "description": description })
}

fn statuses(v: &Value) -> Vec<&str> {
    v[0]["rows"].as_array().unwrap().iter().map(|f| f["status"].as_str().unwrap()).collect()
}

#[tokio::test]
async fn a_reading_recognizes_what_is_recorded_and_does_not_repeat() {
    let p = TestApp::logged_in().await;
    let (a, b) = (p.account("One", "COP", 0).await, p.account("Two", "COP", 0).await);
    p.ok("POST", "/api/transactions", tx("expense", &a, 5_000, "2027-01-14")).await;
    p.ok("POST", "/api/transactions", tx("income", &b, 9_000, "2027-01-20")).await;
    let d = reading(
        &a,
        json!([
            row("2027-01-15", -5_000, "STORE"),
            row("2027-01-19", -9_000, "ENVIASTE A TWO"),
            row("2027-01-21", -300, "CAFE"),
            row("2027-01-21", -300, "CAFE")
        ]),
        json!([{ "to": "2027-01-31", "balance": -14_600 }]),
    );
    let preview = p.ok("POST", "/api/imports/reading/preview", d.clone()).await;
    assert_eq!(statuses(&preview), ["matches", "transfer", "new", "new"]);
    assert_eq!(p.balance(&a).await, -5_000);

    let v = p.ok("POST", "/api/imports/reading", d.clone()).await;
    let t = &v[0]["rows"][1]["transaction"];
    assert_eq!((&t["kind"], &t["date"]), (&json!("transfer"), &json!("2027-01-19")));
    assert_eq!(t["entries"][0]["account_id"], json!(a));
    assert_eq!(t["entries"][1]["date"], "2027-01-20");
    assert_eq!((p.balance(&a).await, p.balance(&b).await), (-14_600, 9_000));
    // As it matches the bank, the account is closed on that date.
    let c = p.ok("GET", "/api/accounts", Value::Null).await;
    assert_eq!(c[0]["closed_until"], "2027-01-31");

    let other = p.ok("POST", "/api/imports/reading", d).await;
    assert_eq!(statuses(&other), ["already_imported"; 4]);
    assert_eq!(p.balance(&a).await, -14_600);

    // Undoing gives back the income that had been joined.
    let list = p.ok("GET", "/api/imports", Value::Null).await;
    let first = list.as_array().unwrap().iter().find(|i| i["transactions"] == 2).unwrap();
    let path = format!("/api/imports/{}/undo", first["id"].as_str().unwrap());
    p.ok("POST", &path, Value::Null).await;
    assert_eq!((p.balance(&a).await, p.balance(&b).await), (-5_000, 9_000));
    let l =
        p.ok("GET", &format!("/api/transactions?account_id={b}&kind=income"), Value::Null).await;
    assert_eq!(l["transactions"][0]["date"], "2027-01-20");
}

#[tokio::test]
async fn respects_what_is_skipped_or_separated() {
    let p = TestApp::logged_in().await;
    let a = p.account("One", "COP", 0).await;
    p.ok("POST", "/api/transactions", tx("expense", &a, 5_000, "2027-01-14")).await;
    let mut d = reading(
        &a,
        json!([row("2027-01-15", -5_000, "A"), row("2027-01-16", -70, "B")]),
        json!([]),
    );
    d["readings"][0]["separate"] = json!([0]);
    d["readings"][0]["skip"] = json!([1]);
    let v = p.ok("POST", "/api/imports/reading", d).await;
    assert_eq!(statuses(&v), ["new", "skipped"]);
    assert_eq!(p.balance(&a).await, -10_000);
}

#[tokio::test]
async fn the_csv_remembers_the_bank_template() {
    let p = TestApp::logged_in().await;
    let text = "Fecha;Detalle;Valor\n03/02/2027;Pago;45.000,50\n25/02/2027;Otro;1.000,00\n";
    let v = p.ok("POST", "/api/imports/csv", json!({ "text": text, "options": null })).await;
    assert_eq!((&v["rows"][0]["amount"], &v["template"]), (&json!(4_500_050), &Value::Null));
    let mut o = v["options"].clone();
    o["amount"]["invert"] = json!(true);
    let template = json!({ "headers": v["headers"], "options": o });
    p.ok("PUT", "/api/csv-templates/My%20bank", template).await;
    let v = p.ok("POST", "/api/imports/csv", json!({ "text": text, "options": null })).await;
    assert_eq!((&v["rows"][0]["amount"], &v["template"]), (&json!(-4_500_050), &json!("My bank")));
    let wrong = json!({ "text": "hola", "options": null });
    assert_eq!(
        p.request("POST", "/api/imports/csv", wrong).await.0,
        StatusCode::UNPROCESSABLE_ENTITY
    );
}

#[tokio::test]
async fn rejects_files_that_are_not_from_actual() {
    let p = TestApp::logged_in().await;
    for garbage in [&b"not a zip"[..], b""] {
        let s = form(
            "/api/imports/actual/preview",
            &p.cookie,
            garbage,
            &json!({ "statements": [], "accounts": [] }),
        );
        let r = p.app.clone().oneshot(s).await.unwrap();
        assert_eq!(r.status(), StatusCode::UNPROCESSABLE_ENTITY);
    }
}

#[tokio::test]
async fn a_file_made_to_take_the_memory_is_not_read() {
    let p = TestApp::logged_in().await;
    let endless = "DROP TABLE v_transactions; CREATE VIEW v_transactions AS
        WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n LIMIT 200001)
        SELECT i AS id, 'n' AS account, NULL AS category, 1 AS amount, NULL AS payee,
          '' AS imported_payee, '' AS notes, 20270101 AS date, NULL AS transfer_id, 1 AS cleared,
          0 AS starting_balance_flag, 0 AS is_child, NULL AS parent_id, i AS sort_order FROM n;
        CREATE TABLE unused (x);";
    let endless = endless.replace("SELECT i AS id", "SELECT 'x' || i AS id");
    let long = "UPDATE v_transactions SET notes = hex(zeroblob(60000)) WHERE id = 'ng';";
    let options = json!({ "statements": [], "accounts": [] });
    for (zip, code) in [
        (zip_of(&endless, 0), "too_many_rows"),
        (zip_of(long, 0), "not_actual_export"),
        (zip_of("", 16), "not_actual_export"),
    ] {
        let s = form("/api/imports/actual/preview", &p.cookie, &zip, &options);
        let r = p.app.clone().oneshot(s).await.unwrap();
        let data = r.into_body().collect().await.unwrap().to_bytes();
        assert_eq!(serde_json::from_slice::<Value>(&data).unwrap()["code"], code);
    }
    for text in ["\n".repeat(200_001), ",".repeat(2_000_001)] {
        let body = json!({ "text": text, "options": null });
        let (_, v) = p.request("POST", "/api/imports/csv", body).await;
        assert_eq!(v["code"], "too_many_rows");
    }
}

#[tokio::test]
async fn reconciles_explains_closes_and_warns_if_something_changes() {
    let p = TestApp::logged_in().await;
    let a = p.account("One", "COP", 100_000).await;
    p.ok("POST", "/api/transactions", tx("expense", &a, 20_000, "2027-03-02")).await;
    let duplicate =
        p.ok("POST", "/api/transactions", tx("expense", &a, 20_000, "2027-03-03")).await;
    let path = format!("/api/accounts/{a}/reconciliation?date=2027-03-15&balance=80000");
    let v = p.ok("GET", &path, Value::Null).await;
    assert_eq!(
        (v["keel_balance"].as_i64(), v["difference"].as_i64()),
        (Some(60_000), Some(20_000))
    );
    assert_eq!(v["explanations"][0]["reason"], "duplicate");
    assert_eq!(v["explanations"][0]["ids"][1], duplicate["id"]);

    let closing = json!({ "date": "2027-03-15", "balance": 80_000 });
    let closings = format!("/api/accounts/{a}/closings");
    assert_eq!(
        p.request("POST", &closings, closing.clone()).await.0,
        StatusCode::UNPROCESSABLE_ENTITY
    );
    let remove = format!("/api/transactions/{}?version=1", duplicate["id"].as_str().unwrap());
    p.ok("DELETE", &remove, Value::Null).await;
    let c = p.ok("POST", &closings, closing).await;
    assert_eq!((&c["closed_until"], &c["closed_change"]), (&json!("2027-03-15"), &json!(0)));

    // A later transaction does not alter the closing. An earlier one does, and it is named.
    let unconfirmed = format!("/api/transactions?account_id={a}&verified=false&kind=expense");
    assert_eq!(p.ok("GET", &unconfirmed, Value::Null).await["transactions"], json!([]));
    p.clock.fetch_add(60, std::sync::atomic::Ordering::Relaxed);
    let old = with(tx("expense", &a, 700, "2027-03-01"), json!({ "description": "Forgotten" }));
    p.ok("POST", "/api/transactions", old).await;
    let c = p.ok("GET", "/api/accounts", Value::Null).await;
    assert_eq!(c[0]["closed_change"], -700);
    let v = p
        .ok("GET", &format!("/api/accounts/{a}/reconciliation?date=2027-03-15"), Value::Null)
        .await;
    assert_eq!(v["closings"][0]["changed"][0]["description"], "Forgotten");
    assert_eq!(
        p.ok("GET", &unconfirmed, Value::Null).await["transactions"].as_array().unwrap().len(),
        1
    );
    let c = p.ok("DELETE", &format!("{closings}/2027-03-15"), Value::Null).await;
    assert_eq!(c["closed_until"], Value::Null);
}

#[tokio::test]
async fn a_backup_restores_into_a_clean_installation() {
    let p = TestApp::logged_in().await;
    let a = p.account("One", "COP", 100_000).await;
    let backups = p.ok("POST", "/api/backups", Value::Null).await;
    assert_eq!(backups[0]["name"], "keel-2027-03-15.db");
    // This happens after the backup: it must not show up when restoring.
    p.ok("POST", "/api/transactions", tx("expense", &a, 5, "2027-03-02")).await;
    let r = p
        .app
        .clone()
        .oneshot(http_request("GET", "/api/backups/keel-2027-03-15.db", &p.cookie, &Value::Null))
        .await
        .unwrap();
    let data = r.into_body().collect().await.unwrap().to_bytes();
    let nothing = p.request("GET", "/api/backups/..%2Fkeel.db", Value::Null).await;
    assert_eq!(nothing.0, StatusCode::NOT_FOUND);

    let clean = tempfile::tempdir().unwrap();
    let file = clean.path().join("downloaded.db");
    std::fs::write(&file, data).unwrap();
    let config = Config {
        data: clean.path().join("data"),
        backups: clean.path().join("backups"),
        web: clean.path().into(),
        port: 0,
        https: false,
        prices: None,
        plugins: None,
        plugin_sites: keel_infrastructure::config::PluginSites::Off,
        rates: None,
        providers: vec![],
        discord: None,
        telegram: None,
    };
    let clock = Clock::system().unwrap();
    backups::restore(&config, &file, &clock, None).unwrap();
    let total = || -> i64 {
        Connection::open(config.data.join("keel.db"))
            .unwrap()
            .query_row("SELECT sum(amount) FROM entries", [], |f| f.get(0))
            .unwrap()
    };
    assert_eq!(total(), 100_000);
    // A foreign file is rejected and does not touch what is there.
    std::fs::write(&file, b"basura").unwrap();
    assert!(backups::restore(&config, &file, &clock, None).is_err());
    assert_eq!(total(), 100_000);
}
