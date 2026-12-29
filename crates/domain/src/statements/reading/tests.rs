use super::*;
use crate::banks::{BankProduct, CardStyle};
use crate::cards::CardNature;
use crate::money::Currency;
use jiff::civil::date;
use serde_json::{Value, json};

fn banks() -> Banks {
    let of = |code: &str, kind| BankProduct {
        code: Product::parse(code).unwrap(),
        name: code.into(),
        kind,
        currency: Currency::Cop,
        known_as: vec![],
        card: CardStyle::default(),
    };
    Banks(vec![of("wallet", ProductKind::Wallet), of("card", ProductKind::Card)])
}

fn read(v: Value) -> Result<Statement, Flaw> {
    serde_json::from_value::<ReadStatement>(v).unwrap().check(&banks())
}

fn account() -> Value {
    json!({ "product": "wallet", "from": "2027-01-01", "to": "2027-01-31",
        "opening_balance": 100_00, "account": { "final_balance": 250_00, "rows": [
            { "date": "2027-01-05", "description": " Received\n", "amount": 200_00 },
            { "date": "2027-01-09", "description": "Paid", "amount": -50_00 } ] } })
}

fn card() -> Value {
    let line = |day: &str, amount: i64, nature: &str, is_new: bool| {
        json!({ "date": day, "description": "x", "amount": amount, "nature": nature,
            "is_new": is_new, "billed": 0, "remaining": 0, "installment": 1, "installments": 3,
            "monthly_rate": "1.9" })
    };
    json!({ "product": "card", "from": "2027-01-21", "to": "2027-02-20", "opening_balance": -30_00,
        "card": { "due": "2027-03-05", "minimum": 10_00, "total": 80_00, "last4": "12345",
            "lines": [line("2025-06-01", -90_00, "purchase", false),
                line("2027-02-01", -50_00, "purchase", true)] } })
}

fn changed(mut v: Value, path: &str, to: Value) -> Result<Statement, Flaw> {
    *v.pointer_mut(path).unwrap() = to;
    read(v)
}

#[test]
fn whether_it_adds_up_is_calculated_here() {
    let e = read(account()).unwrap();
    assert_eq!((e.unexplained, e.opening_balance(), e.final_balance), (0, 100_00, 250_00));
    assert_eq!(e.rows[0].description, "Received");
    let e = changed(account(), "/account/final_balance", json!(260_00)).unwrap();
    assert_eq!(e.unexplained, 10_00);
    // What it does not know, it does not say.
    let e = changed(account(), "/opening_balance", Value::Null).unwrap();
    assert_eq!((e.unexplained, e.opening_balance()), (0, 100_00));
}

#[test]
fn the_rows_of_a_card_are_its_new_lines() {
    let e = read(card()).unwrap();
    assert_eq!((e.rows.len(), e.final_balance, e.unexplained), (1, -80_00, 0));
    assert_eq!(e.rows[0].nature, Some(CardNature::Purchase));
    let c = e.card.unwrap();
    assert_eq!((c.lines.len(), c.from, c.last4), (2, date(2027, 1, 21), None));
}

#[test]
fn it_only_speaks_of_its_products() {
    let e = changed(account(), "/product", json!("other"));
    assert_eq!(e, Err(Flaw::UnknownProduct("other".into())));
    assert_eq!(changed(account(), "/product", json!("card")), Err(Flaw::OtherKind("card".into())));
    assert_eq!(changed(card(), "/product", json!("wallet")), Err(Flaw::OtherKind("wallet".into())));
}

#[test]
fn what_makes_no_sense_is_not_taken() {
    assert_eq!(changed(account(), "/to", json!("2026-12-31")), Err(Flaw::Period));
    assert_eq!(changed(account(), "/to", json!("2029-01-01")), Err(Flaw::Period));
    let far = changed(account(), "/account/rows/0/date", json!("2025-01-05"));
    assert_eq!(far, Err(Flaw::Date(date(2025, 1, 5))));
    let late = changed(card(), "/card/due", json!("2027-02-19"));
    assert_eq!(late, Err(Flaw::Date(date(2027, 2, 19))));
    let many = i64::MAX;
    for path in ["/account/final_balance", "/account/rows/1/amount", "/opening_balance"] {
        assert_eq!(changed(account(), path, json!(many)), Err(Flaw::Amount(many)), "{path}");
    }
    assert_eq!(changed(card(), "/card/minimum", json!(-1)), Err(Flaw::Amount(-1)));
    let nature = changed(card(), "/card/lines/1/nature", Value::Null);
    assert_eq!(nature, Err(Flaw::NoNature("x".into())));
    let many = changed(card(), "/card/lines/1/installments", json!(1000));
    assert_eq!(many, Err(Flaw::Installments));
}

#[test]
fn many_large_amounts_do_not_overflow() {
    let row = |amount: i64| json!({ "date": "2027-01-05", "description": "x", "amount": amount });
    let rows = [row(MAX_AMOUNT), row(MAX_AMOUNT), row(-MAX_AMOUNT), row(-MAX_AMOUNT)];
    let e = changed(account(), "/account/rows", json!(rows));
    assert!(matches!(e, Err(Flaw::Amount(_))));
    let e = changed(account(), "/account/rows", json!(vec![row(1); MAX_ROWS + 1]));
    assert_eq!(e, Err(Flaw::TooManyRows));
}

#[test]
fn a_date_at_the_end_of_time_does_not_break_it() {
    let e = json!({ "product": "wallet", "from": "9999-12-31", "to": "9999-12-31",
        "account": { "final_balance": 0, "rows": [] } });
    assert_eq!(read(e), Err(Flaw::Period));
}
