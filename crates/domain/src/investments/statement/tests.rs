use super::*;
use crate::investments::platforms::Platform;
use crate::money::{Currency, MAX_AMOUNT};
use serde_json::{Value, json};

fn platforms() -> Platforms {
    let code = Product::parse("demo_broker").unwrap();
    Platforms(vec![Platform { code, name: "Demo".into(), currency: Currency::Usd }])
}

/// 1,000.00 at the beginning, 500.00 come in and four shares are bought.
fn answer() -> Value {
    json!({
        "platform": "demo_broker", "from": "2027-01-01", "to": "2027-01-31",
        "opening_cash": 1_000_00, "final_cash": 1_099_00,
        "cash": [{ "date": "2027-01-04", "description": " From my bank ", "amount": 500_00, "kind": "transfer" }],
        "assets": [{ "code": "DEMO", "name": "Demo Corp", "kind": "stock", "units": "4" }],
        "operations": [{ "asset": "DEMO", "date": "2027-01-05", "kind": "buy", "units": "4", "amount": 400_00, "fee": 1_00 }],
    })
}

fn check(v: Value) -> Result<InvestmentStatement, InvestmentFlaw> {
    serde_json::from_value::<ReadInvestments>(v).unwrap().check(&platforms())
}

fn with(change: impl Fn(&mut Value)) -> Result<InvestmentStatement, InvestmentFlaw> {
    let mut v = answer();
    change(&mut v);
    check(v)
}

#[test]
fn a_statement_that_adds_up_is_taken_whole() {
    let s = check(answer()).unwrap();
    assert_eq!((s.unexplained, s.cash.len(), s.operations.len()), (0, 1, 1));
    assert_eq!(s.cash[0].description, "From my bank");
    assert_eq!(s.assets[0].units.map(|u| u.to_string()).as_deref(), Some("4"));
}

#[test]
fn says_how_much_cash_nothing_explains() {
    assert_eq!(with(|v| v["final_cash"] = json!(1_100_00)).unwrap().unexplained, 1_00);
    // Without one of the two balances nobody can tell.
    assert_eq!(with(|v| v["opening_cash"] = Value::Null).unwrap().unexplained, 0);
}

#[test]
fn what_makes_no_sense_is_not_taken() {
    let flaw = |change: fn(&mut Value)| with(change).unwrap_err();
    let unknown = |v: &mut Value| v["platform"] = json!("other");
    assert_eq!(flaw(unknown), InvestmentFlaw::UnknownPlatform("other".into()));
    assert_eq!(flaw(|v| v["to"] = json!("2028-06-01")), Flaw::Period.into());
    let years_ago = |v: &mut Value| v["operations"][0]["date"] = json!("2020-01-01");
    assert!(matches!(flaw(years_ago), InvestmentFlaw::Common(Flaw::Date(_))));
    let of_nothing = |v: &mut Value| v["operations"][0]["asset"] = json!("OTHER");
    assert_eq!(flaw(of_nothing), InvestmentFlaw::UnknownAsset("OTHER".into()));
    let twice = |v: &mut Value| v["assets"] = json!([v["assets"][0], v["assets"][0]]);
    assert_eq!(flaw(twice), InvestmentFlaw::AssetTwice("DEMO".into()));
    let nameless = |v: &mut Value| v["assets"][0]["name"] = json!(" ");
    assert!(matches!(flaw(nameless), InvestmentFlaw::AssetName(_)));
    let huge = |v: &mut Value| v["cash"][0]["amount"] = json!(MAX_AMOUNT + 1);
    assert!(matches!(flaw(huge), InvestmentFlaw::Common(Flaw::Amount(_))));
    let no_units = |v: &mut Value| v["operations"][0]["units"] = json!("0");
    assert!(matches!(flaw(no_units), InvestmentFlaw::Operation(..)));
    let negative = |v: &mut Value| v["operations"][0]["fee"] = json!(-1);
    assert!(matches!(flaw(negative), InvestmentFlaw::Common(Flaw::Amount(-1))));
}

#[test]
fn a_dividend_has_no_units() {
    let dividend =
        json!({ "asset": "DEMO", "date": "2027-01-20", "kind": "dividend", "amount": 3_00 });
    let s = with(|v| v["operations"] = json!([dividend])).unwrap();
    assert!(s.operations[0].units.is_zero());
    let with_units = |v: &mut Value| {
        v["operations"][0]["kind"] = json!("dividend");
    };
    assert!(matches!(with(with_units), Err(InvestmentFlaw::Operation(..))));
}
