//! CDTs, funds, stocks and dollars end to end. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::{Json, Router, extract::Query, http::StatusCode, routing::get};
use common::*;
use keel_infrastructure::prices;
use serde_json::{Value, json};
use std::collections::HashMap;
use std::sync::{
    Arc,
    atomic::{AtomicBool, Ordering},
};
use uuid::Uuid;

fn id() -> String {
    Uuid::now_v7().to_string()
}

fn code(v: &Value) -> &str {
    v["code"].as_str().unwrap()
}

fn terms(principal: i64, opened: &str, maturity: &str, payout: &str) -> Value {
    json!({ "principal": principal, "annual": "10", "opened": opened, "maturity": maturity,
        "day_count": "360", "payout": payout, "withholding": "4" })
}

fn new_cdt(account: &str, terms: Value, from: Option<&str>) -> Value {
    let funding =
        from.map(|a| json!({ "transaction_id": id(), "account_id": a, "charges_gmf": false }));
    json!({ "id": id(), "place": { "account_id": account, "name": "CDT North Bank" },
        "name": "CDT 180 días", "terms": terms, "funding": funding })
}

fn receipt(date: &str, amount: i64, to: Option<&str>) -> Value {
    json!({ "date": date, "amount": amount, "transaction_id": id(), "to_account_id": to })
}

async fn portfolio(p: &TestApp) -> Value {
    p.ok("GET", "/api/investments", Value::Null).await
}

/// Value, cash and gain of the only investment account.
async fn figures(p: &TestApp) -> (i64, i64, i64) {
    let a = portfolio(p).await["accounts"][0].clone();
    let n = |k: &str| a[k].as_i64().unwrap();
    (n("value"), n("cash"), n("gain"))
}

async fn cdt(p: &TestApp) -> Value {
    portfolio(p).await["accounts"][0]["cdts"][0].clone()
}

/// Income and expenses of the month: what is invested must never show up there.
async fn month(p: &TestApp) -> Value {
    p.ok("GET", "/api/summary", Value::Null).await["currencies"].clone()
}

#[tokio::test]
async fn a_cdt_grows_ends_and_returns_to_the_bank() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 20_000_000_00).await;
    let place = id();
    let c =
        new_cdt(&place, terms(10_000_000_00, "2027-03-15", "2028-03-15", "maturity"), Some(&bank));
    p.ok("POST", "/api/cdts", c.clone()).await;
    // The same request, again.
    p.ok("POST", "/api/cdts", c.clone()).await;
    assert_eq!(p.balance(&bank).await, 10_000_000_00);
    assert_eq!(figures(&p).await, (10_000_000_00, 0, 0));

    // Half a year later: 1.1^(180/360) − 1 = 4.8808848 %, minus 4 % of it.
    p.go_to("2027-09-15").await;
    let (value, cash, gain) = figures(&p).await;
    assert_eq!((value, cash), (10_000_000_00 + gain, 0));
    assert_eq!(gain, 488_088_48 - 19_523_54);
    let v = p.ok("GET", "/api/accounts", Value::Null).await;
    let account = v.as_array().unwrap().iter().find(|a| a["id"] == place.as_str()).unwrap().clone();
    assert_eq!(
        (account["value"].as_i64(), account["balance"].as_i64()),
        (Some(value), Some(10_000_000_00))
    );

    p.go_to("2028-03-20").await;
    let c = cdt(&p).await;
    assert_eq!(
        (c["status"].as_str(), c["at_maturity"].as_i64()),
        (Some("matured"), Some(10_960_000_00))
    );
    let path = format!("/api/cdts/{}/closing", c["id"].as_str().unwrap());
    // The bank paid a few pesos less than calculated.
    let r = receipt("2028-03-15", 10_959_990_00, Some(&bank));
    p.ok("PUT", &path, r.clone()).await;
    p.ok("PUT", &path, r).await;
    assert_eq!(p.balance(&bank).await, 20_959_990_00);
    assert_eq!(figures(&p).await, (0, 0, 959_990_00));
    assert_eq!(month(&p).await, json!([]));

    // Undoing it takes the money back out of the bank.
    p.ok("DELETE", &path, Value::Null).await;
    assert_eq!(p.balance(&bank).await, 10_000_000_00);
    assert_eq!(cdt(&p).await["status"], "matured");
}

#[tokio::test]
async fn periodic_interest_is_received_only_once_and_in_order() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 10_000_000_00).await;
    let place = id();
    let c =
        new_cdt(&place, terms(10_000_000_00, "2027-01-31", "2027-04-30", "monthly"), Some(&bank));
    let path = format!("/api/cdts/{}", c["id"].as_str().unwrap());
    p.ok("POST", "/api/cdts", c).await;
    let c = cdt(&p).await;
    // 1.1^(1/12) − 1, minus 4 %.
    let net = 79_741_40 - 3_189_66;
    assert_eq!(
        c["pending"],
        json!([{ "date": "2027-02-28",
        "interest": { "gross": 79_741_40, "withheld": 3_189_66, "net": net } }])
    );
    assert_eq!(c["next"]["date"], "2027-03-31");

    let february = format!("{path}/payments/2027-02-28");
    let r = receipt("2027-03-01", net, Some(&bank));
    let (a, b) = tokio::join!(p.ok("PUT", &february, r.clone()), p.ok("PUT", &february, r));
    assert_eq!(a["received"], b["received"]);
    assert_eq!(p.balance(&bank).await, net);
    let before = figures(&p).await;
    assert_eq!(before.1, 0);

    // One that has not arrived, and one that is not on a date.
    for date in ["2027-03-31", "2027-02-27", "2027-04-30"] {
        let (s, v) = p
            .request("PUT", &format!("{path}/payments/{date}"), receipt("2027-03-01", net, None))
            .await;
        assert_eq!((s, code(&v)), (StatusCode::CONFLICT, "cdt_payment_not_pending"), "{date}");
    }

    // It cannot end while there is interest to answer.
    p.go_to("2027-04-30").await;
    let closing = format!("{path}/closing");
    let (_, v) = p.request("PUT", &closing, receipt("2027-04-30", 10_000_000_00, None)).await;
    assert_eq!(code(&v), "cdt_payments_pending");
    p.ok("PUT", &format!("{path}/payments/2027-03-31"), receipt("2027-03-31", net, None)).await;
    p.ok("PUT", &closing, receipt("2027-04-30", 10_000_000_00 + net, None)).await;
    // What was not taken out stays as cash.
    assert_eq!(figures(&p).await, (10_000_000_00 + 2 * net, 10_000_000_00 + 2 * net, 3 * net));

    // Forgetting an interest needs it open again.
    let (_, v) = p.request("DELETE", &february, Value::Null).await;
    assert_eq!(code(&v), "cdt_closed");
    p.ok("DELETE", &closing, Value::Null).await;
    p.ok("DELETE", &february, Value::Null).await;
    assert_eq!(p.balance(&bank).await, 0);
}

#[tokio::test]
async fn renewing_moves_the_money_once_and_can_be_undone() {
    let mut p = TestApp::logged_in().await;
    // The money was already there, as after importing.
    let place = id();
    p.ok("POST", "/api/accounts", json!({ "id": place, "name": "CDT Cloud", "kind": "investment",
        "currency": "COP", "charges_gmf": false, "opening_balance": 300_000_00, "opening_date": "2027-03-01" })).await;
    let first = new_cdt(&place, terms(300_000_00, "2026-03-15", "2027-03-15", "maturity"), None);
    let old = first["id"].as_str().unwrap().to_owned();
    p.ok("POST", "/api/cdts", first).await;
    assert_eq!(figures(&p).await, (328_800_00, 0, 28_800_00));

    let renewal = json!({ "id": id(), "date": "2027-03-15", "amount": 328_800_00, "name": "CDT 2",
        "terms": terms(320_000_00, "2027-03-15", "2027-09-15", "maturity") });
    let path = format!("/api/cdts/{old}/renewal");
    p.ok("POST", &path, renewal.clone()).await;
    let new = p.ok("POST", &path, renewal).await;
    assert_eq!(new["renewed_from"], old.as_str());
    // 8,800 were left over.
    assert_eq!(figures(&p).await, (328_800_00, 8_800_00, 28_800_00));

    let (_, v) = p.request("DELETE", &format!("/api/cdts/{old}/closing"), Value::Null).await;
    assert_eq!(code(&v), "cdt_renewed");
    let new = format!("/api/cdts/{}?version={}", new["id"].as_str().unwrap(), new["version"]);
    p.ok("DELETE", &new, Value::Null).await;
    assert_eq!(cdt(&p).await["status"], "matured");
    assert_eq!(figures(&p).await, (328_800_00, 0, 28_800_00));
    p.go_to("2027-04-15").await;
    assert_eq!(figures(&p).await.0, 328_800_00, "it earns nothing after the maturity");
}

#[tokio::test]
async fn correcting_a_cdt_moves_its_transfer() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 5_000_000_00).await;
    let place = id();
    let c =
        new_cdt(&place, terms(1_000_000_00, "2027-03-01", "2027-09-01", "monthly"), Some(&bank));
    let path = format!("/api/cdts/{}", c["id"].as_str().unwrap());
    p.ok("POST", "/api/cdts", c).await;
    let edit = |version: i64, t: Value| json!({ "version": version, "name": "CDT", "terms": t });
    p.ok("PUT", &path, edit(1, terms(1_500_000_00, "2027-03-02", "2027-09-02", "monthly"))).await;
    assert_eq!(p.balance(&bank).await, 3_500_000_00);
    assert_eq!(figures(&p).await.1, 0);
    let (s, v) =
        p.request("PUT", &path, edit(1, terms(1, "2027-03-02", "2027-09-02", "monthly"))).await;
    assert_eq!((s, code(&v)), (StatusCode::CONFLICT, "investment_changed"));
    let (_, v) =
        p.request("PUT", &path, edit(2, terms(1_00, "2027-03-02", "2027-03-02", "monthly"))).await;
    assert_eq!(code(&v), "invalid_cdt_terms");
    let (_, v) =
        p.request("PUT", &path, edit(2, terms(1_00, "2027-03-16", "2027-09-02", "monthly"))).await;
    assert_eq!(code(&v), "future_investment");
    // Deleting it leaves the bank as it was.
    p.ok("DELETE", &format!("{path}?version=2"), Value::Null).await;
    assert_eq!(p.balance(&bank).await, 5_000_000_00);
}

#[tokio::test]
async fn does_not_count_twice_what_the_bank_already_brought() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 5_000_000_00).await;
    let place = id();
    p.ok(
        "POST",
        "/api/cdts",
        new_cdt(&place, terms(1_000_000_00, "2026-03-15", "2027-03-15", "maturity"), None),
    )
    .await;
    let c = cdt(&p).await;
    p.ok("POST", "/api/transactions", tx("income", &bank, 1_096_000_00, "2027-03-15")).await;
    let path = format!("/api/cdts/{}/closing", c["id"].as_str().unwrap());
    let (s, v) = p.request("PUT", &path, receipt("2027-03-14", 1_096_000_00, Some(&bank))).await;
    assert_eq!(
        (s, &v),
        (StatusCode::CONFLICT, &json!({ "code": "money_already_recorded", "date": "2027-03-15" }))
    );
    assert_eq!(p.balance(&bank).await, 6_096_000_00);
    // It can stay in the account and that income be turned into the transfer.
    p.ok("PUT", &path, receipt("2027-03-14", 1_096_000_00, None)).await;
    assert_eq!(figures(&p).await.1, 96_000_00);
    p.go_to("2027-03-16").await;
    // The same with the opening.
    p.ok("POST", "/api/transactions", tx("expense", &bank, 700_000_00, "2027-03-16")).await;
    let again =
        new_cdt(&place, terms(700_000_00, "2027-03-16", "2027-09-16", "maturity"), Some(&bank));
    let (_, v) = p.request("POST", "/api/cdts", again).await;
    assert_eq!(code(&v), "money_already_recorded");
    assert_eq!(portfolio(&p).await["accounts"][0]["cdts"].as_array().unwrap().len(), 1);
}

async fn asset(
    p: &TestApp,
    account: &str,
    name: &str,
    currency: &str,
    fund: Option<&str>,
) -> String {
    let id = id();
    p.ok(
        "POST",
        "/api/assets",
        json!({ "id": id, "name": name,
        "place": { "account_id": account, "name": "Broker", "currency": currency },
        "kind": if fund.is_some() { "fund" } else { "stock" }, "fund_code": fund }),
    )
    .await;
    id
}

fn operation(kind: &str, date: &str, units: &str, amount: i64, fee: i64) -> Value {
    json!({ "id": id(), "version": 0, "date": date, "kind": kind, "units": units,
        "amount": amount, "fee": fee, "fx": null })
}

#[tokio::test]
async fn buys_sells_and_values_a_stock() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 2_000_000_00).await;
    let place = id();
    let stock = asset(&p, &place, "Cement", "COP", None).await;
    let to = |d: Value| with(d, json!({ "to_account_id": place }));
    p.ok("POST", "/api/transactions", to(tx("transfer", &bank, 1_000_000_00, "2027-02-01"))).await;
    let path = format!("/api/assets/{stock}/operations");
    let buy = operation("buy", "2027-02-02", "10", 400_000_00, 10_000_00);
    p.ok("PUT", &path, buy.clone()).await;
    let v = p.ok("PUT", &path, buy.clone()).await;
    assert_eq!(v["operations"].as_array().unwrap().len(), 1);
    // Without another price, the one of the purchase.
    assert_eq!(
        v["asset"]["price"],
        json!({ "date": "2027-02-02", "price": "40000", "source": "operation" })
    );
    assert_eq!(figures(&p).await, (990_000_00, 590_000_00, -10_000_00));

    let price = |date: &str, x: &str| json!({ "date": date, "price": x });
    let prices = format!("/api/assets/{stock}/prices");
    p.ok("PUT", &prices, price("2027-03-10", "50000.5")).await;
    assert_eq!(figures(&p).await, (1_090_005_00, 590_000_00, 90_005_00));
    p.ok("PUT", &path, operation("sell", "2027-03-11", "4", 210_000_00, 5_000_00)).await;
    p.ok("PUT", &path, operation("dividend", "2027-03-12", "0", 8_000_00, 0)).await;
    let v = p.ok("GET", &format!("/api/assets/{stock}"), Value::Null).await;
    let a = &v["asset"];
    // The sale at 52,500 is newer than the typed price.
    assert_eq!((a["units"].as_str(), a["value"].as_i64()), (Some("6"), Some(315_000_00)));
    assert_eq!((a["cost"].as_i64(), a["realized"].as_i64()), (Some(246_000_00), Some(41_000_00)));
    assert_eq!((a["dividends"].as_i64(), a["gain"].as_i64()), (Some(8_000_00), Some(118_000_00)));
    assert_eq!(figures(&p).await, (1_118_000_00, 803_000_00, 118_000_00));
    // The value is what went in plus what was gained, and none of it is income of the month.
    assert_eq!(p.balance(&place).await, 1_000_000_00);
    assert_eq!(month(&p).await, json!([]));
}

#[tokio::test]
async fn an_operation_that_breaks_the_history_is_not_saved() {
    let p = TestApp::logged_in().await;
    let stock = asset(&p, &id(), "Cement", "COP", None).await;
    let path = format!("/api/assets/{stock}/operations");
    let buy = operation("buy", "2027-02-10", "5", 100_000_00, 0);
    p.ok("PUT", &path, buy.clone()).await;
    p.ok("PUT", &path, operation("sell", "2027-02-20", "5", 120_000_00, 0)).await;
    let saved = |v: Value| with(v, json!({ "version": 1 }));

    let (s, v) = p.request("PUT", &path, operation("sell", "2027-02-21", "0.00000001", 1, 0)).await;
    assert_eq!(
        (s, &v),
        (
            StatusCode::UNPROCESSABLE_ENTITY,
            &json!({ "code": "not_enough_units", "date": "2027-02-21" })
        )
    );
    // Neither by moving the purchase after the sale, making it smaller or deleting it.
    for change in [json!({ "date": "2027-02-21" }), json!({ "units": "4" })] {
        let (_, v) = p.request("PUT", &path, with(saved(buy.clone()), change)).await;
        assert_eq!(code(&v), "not_enough_units");
    }
    let one = format!("{path}/{}?version=1", buy["id"].as_str().unwrap());
    let (_, v) = p.request("DELETE", &one, Value::Null).await;
    assert_eq!(code(&v), "not_enough_units");
    for (bad, error) in [
        (operation("buy", "2027-02-10", "0", 100, 0), "invalid_operation"),
        (operation("sell", "2027-02-10", "1", 100, 200), "invalid_operation"),
        (operation("dividend", "2027-02-10", "1", 100, 0), "invalid_operation"),
        (operation("buy", "2027-03-16", "1", 100, 0), "future_investment"),
        (operation("buy", "2027-02-10", "-1", 100, 0), "invalid_data"),
    ] {
        assert_eq!(code(&p.request("PUT", &path, bad).await.1), error);
    }
    let v = p.ok("GET", &format!("/api/assets/{stock}"), Value::Null).await;
    assert_eq!(v["operations"].as_array().unwrap().len(), 2);
    assert_eq!(v["asset"]["gain"], 20_000_00);
    let (_, v) = p.request("DELETE", &format!("/api/assets/{stock}?version=1"), Value::Null).await;
    assert_eq!(code(&v), "asset_has_operations");
}

#[tokio::test]
async fn separates_what_the_dollar_did_from_what_the_stock_did() {
    let p = TestApp::logged_in().await;
    let stock = asset(&p, &id(), "Acme", "USD", None).await;
    let rate = |date: &str, x: &str| json!({ "currency": "USD", "date": date, "rate": x });
    p.ok("PUT", "/api/rates", rate("2027-02-01", "4000")).await;
    let path = format!("/api/assets/{stock}/operations");
    // Takes the rate in force that day.
    let v = p.ok("PUT", &path, operation("buy", "2027-02-03", "1", 100_00, 0)).await;
    assert_eq!(v["operations"][0]["fx"], "4000");
    p.ok("PUT", "/api/rates", rate("2027-03-15", "3500")).await;
    p.ok(
        "PUT",
        &format!("/api/assets/{stock}/prices"),
        json!({ "date": "2027-03-15", "price": "110" }),
    )
    .await;
    let v = p.ok("GET", &format!("/api/assets/{stock}"), Value::Null).await;
    assert_eq!(v["asset"]["gain"], 10_00);
    assert_eq!(v["asset"]["local"], json!({ "asset": 35_000_00, "currency": -50_000_00 }));
    let (_, v) = p
        .request(
            "PUT",
            "/api/rates",
            json!({ "currency": "COP", "date": "2027-03-01", "rate": "1" }),
        )
        .await;
    assert_eq!(code(&v), "invalid_price");
}

#[tokio::test]
async fn an_investment_account_keeps_what_it_holds() {
    let p = TestApp::logged_in().await;
    let place = id();
    let stock = asset(&p, &place, "Cement", "COP", None).await;
    let path = format!("/api/accounts/{place}");
    let edit = |kind: &str, archived: bool| {
        json!({ "version": 1, "name": "Broker", "kind": kind,
        "charges_gmf": false, "archived": archived })
    };
    let (_, v) = p.request("PUT", &path, edit("bank", false)).await;
    assert_eq!(code(&v), "account_has_investments");
    p.ok(
        "PUT",
        &format!("/api/assets/{stock}/operations"),
        operation("buy", "2027-03-01", "1", 50_00, 0),
    )
    .await;
    // Bought without money in the account: it is worth zero, but by adding a debt and a stock.
    p.ok(
        "PUT",
        &format!("/api/assets/{stock}/prices"),
        json!({ "date": "2027-03-02", "price": "80" }),
    )
    .await;
    let (_, v) = p.request("PUT", &path, edit("investment", true)).await;
    assert_eq!(code(&v), "account_has_balance");
    let bank = p.account("Bank", "COP", 100_00).await;
    let (_, v) = p
        .request(
            "POST",
            "/api/cdts",
            new_cdt(&bank, terms(50_00, "2027-03-01", "2027-09-01", "maturity"), None),
        )
        .await;
    assert_eq!(code(&v), "not_an_investment");
}

#[tokio::test]
async fn the_calendar_shows_what_a_cdt_will_pay() {
    let p = TestApp::logged_in().await;
    let c = new_cdt(&id(), terms(10_000_000_00, "2027-02-10", "2027-04-10", "monthly"), None);
    p.ok("POST", "/api/cdts", c).await;
    let v = p.ok("GET", "/api/calendar?from=2027-03-15&to=2027-04-30", Value::Null).await;
    let net = 79_741_40 - 3_189_66;
    let short = |i: &Value| {
        (i["source"].clone(), i["date"].clone(), i["amount"].clone(), i["status"].clone())
    };
    let overdue: Vec<_> = v["overdue"].as_array().unwrap().iter().map(short).collect();
    let items: Vec<_> = v["items"].as_array().unwrap().iter().map(short).collect();
    assert_eq!(overdue, [(json!("cdt"), json!("2027-03-10"), json!(net), json!("due"))]);
    assert_eq!(
        items,
        [(json!("cdt"), json!("2027-04-10"), json!(10_000_000_00 + net), json!("upcoming"))]
    );
    assert_eq!(v["totals"][0]["to_receive"], 10_000_000_00 + 2 * net);
}

const GOLD: &str = "85-14-900001-1-401";

/// Answers like the public source, or fails.
async fn source(works: Arc<AtomicBool>) -> String {
    let trm = json!([{ "valor": "3500.25", "vigenciadesde": "2027-03-16T00:00:00.000" },
        { "valor": "3450.9", "vigenciadesde": "2027-03-13T00:00:00.000" }]);
    let row = |business: &str, name: &str, kind: &str, value: &str| {
        json!({ "tipo_entidad": "85", "codigo_entidad": "14", "codigo_negocio": business,
            "principal_compartimento": "1", "tipo_participacion": kind, "nombre_entidad": "South Broker",
            "nombre_patrimonio": name, "valor_unidad_operaciones": value })
    };
    let funds = json!([
        row("900001", "FONDO DE INVERSIÓN METALS", "402", "2100.123456"),
        row("900001", "FONDO DE INVERSIÓN METALS", "401", "2345.678912"),
        row("900001", "FONDO DE INVERSIÓN METALS", "401", "2345.678912"),
        row("900002", "FONDO  \u{96} ACCIÓN \u{93}STOCKS\u{94}", "501", "1000")
    ]);
    let up = works.clone();
    let app = Router::new()
        .route("/32sa-8pi3.json", get(move || {
            let answer = if up.load(Ordering::Relaxed) { Ok(Json(trm)) } else { Err(StatusCode::BAD_GATEWAY) };
            async { answer }
        }))
        .route("/qhpu-8ixx.json", get(move |Query(q): Query<HashMap<String, String>>| {
            let answer = if !works.load(Ordering::Relaxed) {
                Err(StatusCode::BAD_GATEWAY)
            } else if q.contains_key("$group") {
                Ok(Json(json!([{ "fecha_corte": "2027-03-14T00:00:00.000", "n": "2" },
                    { "fecha_corte": "2027-03-12T00:00:00.000", "n": "4" }])))
            } else if q["$where"].starts_with("fecha_corte=") {
                assert_eq!(q["$where"], "fecha_corte='2027-03-12'");
                Ok(Json(funds))
            } else {
                assert!(q["$where"].contains("codigo_negocio='900001' AND principal_compartimento='1' AND tipo_participacion='401'"));
                Ok(Json(json!([{ "fecha_corte": "2027-03-14T00:00:00.000", "valor_unidad_operaciones": "7200.5" },
                    { "fecha_corte": "2027-03-12T00:00:00.000", "valor_unidad_operaciones": "2345.678912" }])))
            };
            async { answer }
        }));
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
    url
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn brings_the_prices_and_keeps_the_last_ones_if_the_source_fails() {
    let works = Arc::new(AtomicBool::new(true));
    let mut p = TestApp::logged_in().await;
    p.prices_from(&source(works.clone()).await).await;

    let v = p.ok("GET", "/api/funds?text=inversion%20metals", Value::Null).await;
    let list = v.as_array().unwrap();
    assert_eq!(list.len(), 2, "without the repeated row or the other fund");
    assert_eq!((&list[0]["code"], &list[0]["price"]), (&json!(GOLD), &json!("2345.678912")));

    // The source marks its quotes and dashes with bytes of the old Windows encoding.
    let v = p.ok("GET", "/api/funds?text=accion%20stocks", Value::Null).await;
    assert_eq!(v[0]["name"], "FONDO – ACCIÓN “STOCKS”");

    p.account("Dólares", "USD", 320_00).await;
    let gold = asset(&p, &id(), "Gold", "COP", Some(GOLD)).await;
    p.ok(
        "PUT",
        &format!("/api/assets/{gold}/operations"),
        operation("buy", "2027-03-01", "10", 70_000_00, 0),
    )
    .await;
    assert!(prices::sync(std::slice::from_ref(&p.state), true).await.unwrap());
    let path = format!("/api/assets/{gold}");
    let v = p.ok("GET", &path, Value::Null).await;
    assert_eq!(
        v["asset"]["price"],
        json!({ "date": "2027-03-14", "price": "7200.5", "source": "official" })
    );
    assert_eq!(
        (v["asset"]["value"].as_i64(), v["asset"]["stale"].as_bool()),
        (Some(72_005_00), Some(false))
    );
    // Today's dollar: tomorrow's is already published and does not apply yet.
    let v = p.ok("GET", "/api/rates", Value::Null).await;
    assert_eq!(
        v,
        json!([{ "currency": "USD", "date": "2027-03-13", "rate": "3450.9", "source": "official", "stale": false }])
    );

    // A typed price survives the next round.
    p.ok("PUT", &format!("{path}/prices"), json!({ "date": "2027-03-14", "price": "7000" })).await;
    assert!(prices::sync(std::slice::from_ref(&p.state), true).await.unwrap());
    assert_eq!(p.ok("GET", &path, Value::Null).await["asset"]["value"], 70_000_00);

    works.store(false, Ordering::Relaxed);
    assert_eq!(p.ok("POST", "/api/prices/refresh", Value::Null).await, false);
    let v = p.ok("GET", &path, Value::Null).await;
    assert_eq!(
        (v["asset"]["value"].as_i64(), v["asset"]["stale"].as_bool()),
        (Some(70_000_00), Some(true))
    );
    let v = p.ok("GET", "/api/rates", Value::Null).await;
    assert_eq!((v[0]["rate"].as_str(), v[0]["stale"].as_bool()), (Some("3450.9"), Some(true)));

    // And without a source at all, typing them is enough.
    p.restart().await;
    let (_, v) = p.request("GET", "/api/funds?text=metals", Value::Null).await;
    assert_eq!(code(&v), "prices_unavailable");
    assert!(prices::sync(std::slice::from_ref(&p.state), true).await.unwrap());
}

#[tokio::test]
async fn only_committed_foreign_accounts_wake_the_price_watcher() {
    use std::time::Duration;
    use tokio::time::timeout;

    let p = TestApp::logged_in().await;
    let signal = &p.state.price_wanted;
    let invalid = json!({ "id": id(), "name": "", "kind": "bank", "currency": "USD",
        "charges_gmf": true, "opening_balance": 0, "opening_date": "2027-01-01" });
    assert!(p.request("POST", "/api/accounts", invalid).await.0.is_client_error());
    p.account("Local", "COP", 0).await;
    assert!(timeout(Duration::from_millis(10), signal.notified()).await.is_err());

    p.account("Dollars", "USD", 0).await;
    timeout(Duration::from_secs(1), signal.notified()).await.unwrap();
    let mut cdt = new_cdt(&id(), terms(100_000, "2027-03-15", "2028-03-15", "maturity"), None);
    cdt["place"]["currency"] = json!("USD");
    p.ok("POST", "/api/cdts", cdt).await;
    timeout(Duration::from_secs(1), signal.notified()).await.unwrap();
}
