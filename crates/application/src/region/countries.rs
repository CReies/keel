//! The countries Keel knows, with what each one brings, and which one fits a device.

use super::{DeviceQuery, NumberStyle, Region, TransactionTax};
use jiff::tz::TimeZone;
use keel_domain::money::{Currency, rate::Rate};
use std::sync::LazyLock;

/// The clock of a device says where it is better than its language, which is often of another country.
pub fn propose(device: &DeviceQuery) -> Region {
    let zone = current_name(&device.zone);
    let known = !zone.is_empty() && TimeZone::get(zone).is_ok();
    let spoken = device.language.split(['-', '_']).next_back().unwrap_or_default();
    let found = COUNTRIES
        .iter()
        .find(|c| c.zones.contains(&zone))
        .or_else(|| COUNTRIES.iter().find(|c| !known && c.code == spoken));
    let mut region = found.map_or_else(
        || Region {
            country: None,
            currency: Currency::Usd,
            zone: "Etc/UTC".into(),
            numbers: NumberStyle::Comma,
            tax: None,
        },
        Country::region,
    );
    if known {
        region.zone = zone.into();
    }
    region
}

/// Browsers still use the old name of some zones.
fn current_name(zone: &str) -> &str {
    match zone {
        "America/Buenos_Aires" => "America/Argentina/Buenos_Aires",
        "America/Coral_Harbour" => "America/Atikokan",
        "America/Godthab" => "America/Nuuk",
        "America/Indianapolis" => "America/Indiana/Indianapolis",
        "America/Louisville" => "America/Kentucky/Louisville",
        "Africa/Asmera" => "Africa/Asmara",
        "Asia/Calcutta" => "Asia/Kolkata",
        "Asia/Katmandu" => "Asia/Kathmandu",
        "Asia/Rangoon" => "Asia/Yangon",
        "Asia/Saigon" => "Asia/Ho_Chi_Minh",
        "Atlantic/Faeroe" => "Atlantic/Faroe",
        "Europe/Kiev" => "Europe/Kyiv",
        "Pacific/Enderbury" => "Pacific/Kanton",
        "Pacific/Ponape" => "Pacific/Pohnpei",
        "Pacific/Truk" => "Pacific/Chuuk",
        zone => zone,
    }
}

pub struct Country {
    pub code: &'static str,
    pub currency: Currency,
    numbers: NumberStyle,
    /// The first one is where most people live.
    pub zones: Vec<&'static str>,
}

impl Country {
    pub fn region(&self) -> Region {
        let tax = Rate::parse("0.4")
            .filter(|_| self.code == "CO")
            .map(|percent| TransactionTax { name: "4x1000".into(), percent });
        Region {
            country: Some(self.code.into()),
            currency: self.currency,
            zone: self.zones[0].into(),
            numbers: self.numbers,
            tax,
        }
    }
}

const TABLE: &str = include_str!("countries.txt");

/// The first one is the default. To add one, it is enough to write its line in the table.
pub static COUNTRIES: LazyLock<Vec<Country>> =
    LazyLock::new(|| lines().filter_map(country).collect());

pub(super) fn lines() -> impl Iterator<Item = &'static str> {
    TABLE.lines().filter_map(|l| l.split('#').next()).map(str::trim).filter(|l| !l.is_empty())
}

fn country(line: &'static str) -> Option<Country> {
    let mut words = line.split_whitespace();
    let code = words.next()?;
    let currency = Currency::from_code(words.next()?)?;
    let numbers = match words.next()? {
        "comma" => NumberStyle::Comma,
        "point" => NumberStyle::Point,
        "space" => NumberStyle::Space,
        _ => return None,
    };
    let zones: Vec<_> = words.collect();
    (!zones.is_empty()).then_some(Country { code, currency, numbers, zones })
}
