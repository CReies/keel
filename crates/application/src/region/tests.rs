use super::countries::{COUNTRIES, lines, propose};
use super::*;

fn device(zone: &str, language: &str) -> Region {
    propose(&DeviceQuery { zone: zone.into(), language: language.into() })
}

#[test]
fn whoever_already_used_keel_is_in_colombia() {
    let r = Region::default();
    assert_eq!((r.currency, r.zone.as_str()), (Currency::Cop, "America/Bogota"));
    assert_eq!(r.tax_on(Currency::Cop), Rate::parse("0.4"));
    assert_eq!(r.tax_on(Currency::Usd), None);
    assert_eq!(r.money(-1_234_567_00, Currency::Cop), "$ 1.234.567");
    assert_eq!(r.money(1_250_05, Currency::Usd), "US$ 1.250,05");
}

#[test]
fn every_country_is_complete() {
    // No line is lost for being badly written, and no country is twice.
    assert_eq!(COUNTRIES.len(), lines().count());
    let codes: std::collections::BTreeSet<_> = COUNTRIES.iter().map(|c| c.code).collect();
    assert_eq!(codes.len(), COUNTRIES.len());
    for c in COUNTRIES.iter() {
        assert!(c.region().check().is_ok(), "{}", c.code);
        for zone in &c.zones {
            assert!(TimeZone::get(zone).is_ok(), "{zone}");
        }
    }
}

#[test]
fn proposes_where_the_device_is() {
    assert_eq!(device("America/Santiago", "en-US").country.as_deref(), Some("CL"));
    assert_eq!(device("America/Buenos_Aires", "es-419").currency, Currency::Ars);
    let north = device("America/Tijuana", "es-MX");
    assert_eq!((north.currency, north.zone.as_str()), (Currency::Mxn, "America/Tijuana"));
    // Somewhere else, whatever the language says.
    let tunis = device("Africa/Tunis", "es-ES");
    assert_eq!((tunis.country, tunis.zone.as_str()), (None, "Africa/Tunis"));
    let kyiv = device("Europe/Kiev", "ru-RU");
    assert_eq!((kyiv.country.as_deref(), kyiv.zone.as_str()), (Some("UA"), "Europe/Kyiv"));
    assert_eq!(device("Europe/Belgrade", "").country.as_deref(), Some("RS"));
    assert_eq!(device("nowhere", "es-PE").country.as_deref(), Some("PE"));
    assert!(device("", "").check().is_ok());
}

#[test]
fn the_tax_is_of_the_currency_of_the_country() {
    let r = Region { currency: Currency::Usd, ..Region::default() };
    assert!(r.tax_on(Currency::Cop).is_some());
    assert_eq!(r.tax_on(Currency::Usd), None);
    let other = Region { country: None, ..r };
    assert!(other.tax_on(Currency::Usd).is_some());
}

#[test]
fn writes_the_numbers_of_each_place() {
    let of = |code: &str| COUNTRIES.iter().find(|c| c.code == code).unwrap().region();
    assert_eq!(of("MX").money(1_250_50, Currency::Mxn), "$ 1,250.50");
    assert_eq!(of("CR").money(1_250_50, Currency::Crc), "₡ 1\u{a0}250,50");
    assert_eq!(of("CL").money(1_250_50, Currency::Clp), "$ 1.251");
    assert_eq!(of("DE").money(1_250_50, Currency::Eur), "€ 1.250,50");
    assert_eq!(of("FR").numbers, NumberStyle::Space);
    assert_eq!(of("US").money(5_00, Currency::Cop), "COP 5");
}

#[test]
fn rejects_what_does_not_exist() {
    let good = Region::default;
    let tax = |percent: &str| {
        Some(TransactionTax { name: "IT".into(), percent: Rate::parse(percent).unwrap() })
    };
    for bad in [
        Region { country: Some("XX".into()), ..good() },
        Region { zone: "Mars/Base".into(), ..good() },
        Region { tax: tax("0"), ..good() },
        Region { tax: tax("101"), ..good() },
        Region { tax: Some(TransactionTax { name: " ".into(), ..tax("1").unwrap() }), ..good() },
    ] {
        assert!(bad.check().is_err());
    }
    assert!(Region { tax: tax("0.3"), ..good() }.check().is_ok());
}
