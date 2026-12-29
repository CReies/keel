use super::*;
use crate::banks::{CardStyle, NoticeRule};
use crate::money::Currency;

fn version(text: &str) -> Option<Version> {
    text.parse().ok()
}

fn manifest() -> Manifest {
    let product = BankProduct {
        code: Product::parse("demo_card").unwrap(),
        name: "Demo card".into(),
        kind: ProductKind::Card,
        currency: Currency::Cop,
        known_as: vec!["demo card".into()],
        card: CardStyle::default(),
    };
    Manifest {
        format: FORMAT,
        id: "demo".into(),
        kind: PluginKind::Bank,
        name: "Demo".into(),
        version: Version(1, 0, 0),
        author: "Someone".into(),
        description: String::new(),
        products: vec![product],
        notices: vec![NoticeRules {
            app: "com.demo.app".into(),
            label: "Demo".into(),
            rules: vec![NoticeRule { says: vec!["card".into()], source: "Demo card".into() }],
            ignores_rest: true,
        }],
        platforms: vec![],
        prices: None,
        companion: None,
    }
}

#[test]
fn versions_are_compared_by_their_numbers() {
    assert!(version("1.10.0") > version("1.9.9") && version("2.0.0") > version("1.99.99"));
    assert_eq!(version("1.2.3").unwrap().to_string(), "1.2.3");
    for bad in ["1", "1.2", "1.2.3.4", "1.2.x", "v1.2.3", "1..2", "+1.0.0", "1.0.9999999"] {
        assert_eq!(version(bad), None, "{bad}");
    }
}

#[test]
fn a_complete_card_is_accepted() {
    assert_eq!(manifest().check(), Ok(()));
}

#[test]
fn says_what_is_wrong() {
    let wrong = |change: fn(&mut Manifest)| {
        let mut m = manifest();
        change(&mut m);
        m.check().unwrap_err()
    };
    assert!(wrong(|m| m.id = "../demo".into()).contains("`id`"));
    assert!(wrong(|m| m.name = " ".into()).contains("`name`"));
    // What turns the text around could show a different name.
    assert!(wrong(|m| m.name = "Demo\u{202e}knab".into()).contains("`name`"));
    assert!(wrong(|m| m.author = "x".repeat(41)).contains("more than 40"));
    assert!(wrong(|m| m.products.clear()).contains("at least one"));
    assert!(wrong(|m| m.products.push(m.products[0].clone())).contains("twice"));
    assert!(wrong(|m| m.products[0].card.alternative_percent = Some(0)).contains("`card`"));
    assert!(wrong(|m| m.notices[0].rules[0].says = vec!["x".into(); 31]).contains("more than 30"));
}

fn investment() -> Manifest {
    let platform = Platform {
        code: Product::parse("demo_broker").unwrap(),
        name: "Demo Broker".into(),
        currency: Currency::Usd,
    };
    let kind = PluginKind::Investment;
    Manifest { kind, products: vec![], notices: vec![], platforms: vec![platform], ..manifest() }
}

#[test]
fn a_plugin_of_investments_brings_platforms_prices_or_both() {
    let prices =
        PriceSource { sites: vec!["api.example.com".into()], example: "DEMO".into(), key: None };
    let both = Manifest { prices: Some(prices), ..investment() };
    assert_eq!(both.check(), Ok(()));
    assert_eq!(both.sites(), ["api.example.com"]);
    assert_eq!(Manifest { platforms: vec![], ..both.clone() }.check(), Ok(()));
    let wrong = |m: Manifest| m.check().unwrap_err();
    assert!(wrong(Manifest { platforms: vec![], ..investment() }).contains("or both"));
    assert!(wrong(Manifest { format: 1, ..investment() }).contains("`format`"));
    assert!(
        wrong(Manifest { products: manifest().products, ..investment() }).contains("of a bank")
    );
    assert!(wrong(Manifest { prices: both.prices, ..manifest() }).contains("of investments"));
    let twice = vec![investment().platforms[0].clone(); 2];
    assert!(wrong(Manifest { platforms: twice, ..investment() }).contains("twice"));
}

#[test]
fn what_is_left_out_is_the_usual() {
    let text = r#"{"format":1,"id":"demo","kind":"bank","name":"Demo","version":"1.0.0",
        "author":"Someone","later":true,
        "products":[{"code":"demo","name":"Demo","kind":"wallet","currency":"COP"}]}"#;
    let m: Manifest = serde_json::from_str(text).unwrap();
    assert_eq!(m.check(), Ok(()));
    assert_eq!((m.products[0].card.clone(), m.notices.len()), (CardStyle::default(), 0));
}
