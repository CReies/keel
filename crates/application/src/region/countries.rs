//! The countries Keel knows, with what each one brings, and which one fits a device.

use super::{DeviceQuery, NumberStyle, Region, TransactionTax};
use jiff::tz::TimeZone;
use keel_domain::money::{Currency, rate::Rate};

/// The clock of a device says where it is better than its language, which is often of another country.
pub fn propose(device: &DeviceQuery) -> Region {
    let zone = match device.zone.as_str() {
        // Browsers still use its old name.
        "America/Buenos_Aires" => "America/Argentina/Buenos_Aires",
        zone => zone,
    };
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

pub struct Country {
    pub code: &'static str,
    pub currency: Currency,
    numbers: NumberStyle,
    /// The first one is where most people live.
    pub zones: &'static [&'static str],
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

const fn country(
    code: &'static str,
    currency: Currency,
    numbers: NumberStyle,
    zones: &'static [&'static str],
) -> Country {
    Country { code, currency, numbers, zones }
}

/// The first one is the default.
pub const COUNTRIES: &[Country] = {
    use NumberStyle::{Comma, Point, Space};
    &[
        country("CO", Currency::Cop, Comma, &["America/Bogota"]),
        country(
            "AR",
            Currency::Ars,
            Comma,
            &[
                "America/Argentina/Buenos_Aires",
                "America/Argentina/Cordoba",
                "America/Argentina/Mendoza",
                "America/Argentina/Salta",
                "America/Argentina/Tucuman",
                "America/Argentina/Ushuaia",
            ],
        ),
        country("BO", Currency::Bob, Comma, &["America/La_Paz"]),
        country(
            "CL",
            Currency::Clp,
            Comma,
            &["America/Santiago", "America/Punta_Arenas", "America/Coyhaique", "Pacific/Easter"],
        ),
        country("CR", Currency::Crc, Space, &["America/Costa_Rica"]),
        country("CU", Currency::Cup, Point, &["America/Havana"]),
        country("DO", Currency::Dop, Point, &["America/Santo_Domingo"]),
        country("EC", Currency::Usd, Comma, &["America/Guayaquil", "Pacific/Galapagos"]),
        country("SV", Currency::Usd, Point, &["America/El_Salvador"]),
        country("ES", Currency::Eur, Comma, &["Europe/Madrid", "Africa/Ceuta", "Atlantic/Canary"]),
        country(
            "US",
            Currency::Usd,
            Point,
            &[
                "America/New_York",
                "America/Chicago",
                "America/Denver",
                "America/Phoenix",
                "America/Los_Angeles",
                "America/Anchorage",
                "Pacific/Honolulu",
                "America/Detroit",
                "America/Indiana/Indianapolis",
                "America/Boise",
            ],
        ),
        country("GQ", Currency::Xaf, Comma, &["Africa/Malabo"]),
        country("GT", Currency::Gtq, Point, &["America/Guatemala"]),
        country("HN", Currency::Hnl, Point, &["America/Tegucigalpa"]),
        country(
            "MX",
            Currency::Mxn,
            Point,
            &[
                "America/Mexico_City",
                "America/Cancun",
                "America/Merida",
                "America/Monterrey",
                "America/Matamoros",
                "America/Chihuahua",
                "America/Ciudad_Juarez",
                "America/Ojinaga",
                "America/Mazatlan",
                "America/Bahia_Banderas",
                "America/Hermosillo",
                "America/Tijuana",
            ],
        ),
        country("NI", Currency::Nio, Point, &["America/Managua"]),
        country("PA", Currency::Usd, Point, &["America/Panama"]),
        country("PY", Currency::Pyg, Comma, &["America/Asuncion"]),
        country("PE", Currency::Pen, Point, &["America/Lima"]),
        country("PR", Currency::Usd, Point, &["America/Puerto_Rico"]),
        country("UY", Currency::Uyu, Comma, &["America/Montevideo"]),
        country("VE", Currency::Ves, Comma, &["America/Caracas"]),
    ]
};
