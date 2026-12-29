//! The currencies of ISO 4217, except the seven with three decimals: an amount is always in cents.

use crate::money::divide_rounding;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

macro_rules! currencies {
    ($($name:ident $code:literal)*) => {
        #[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord, Serialize, Deserialize, TS)]
        #[serde(rename_all = "UPPERCASE")]
        #[ts(export, export_to = "shared/")]
        pub enum Currency { $($name),* }

        impl Currency {
            pub const ALL: &[Self] = &[$(Self::$name),*];

            pub fn code(self) -> &'static str {
                match self { $(Self::$name => $code),* }
            }

            pub fn from_code(code: &str) -> Option<Self> {
                match code { $($code => Some(Self::$name),)* _ => None }
            }
        }
    };
}

currencies! {
    Aed "AED" Afn "AFN" All "ALL" Amd "AMD" Aoa "AOA" Ars "ARS" Aud "AUD" Awg "AWG" Azn "AZN"
    Bam "BAM" Bbd "BBD" Bdt "BDT" Bif "BIF" Bmd "BMD" Bnd "BND" Bob "BOB" Brl "BRL" Bsd "BSD"
    Btn "BTN" Bwp "BWP" Byn "BYN" Bzd "BZD" Cad "CAD" Cdf "CDF" Chf "CHF" Clp "CLP" Cny "CNY"
    Cop "COP" Crc "CRC" Cup "CUP" Cve "CVE" Czk "CZK" Djf "DJF" Dkk "DKK" Dop "DOP" Dzd "DZD"
    Egp "EGP" Ern "ERN" Etb "ETB" Eur "EUR" Fjd "FJD" Fkp "FKP" Gbp "GBP" Gel "GEL" Ghs "GHS"
    Gip "GIP" Gmd "GMD" Gnf "GNF" Gtq "GTQ" Gyd "GYD" Hkd "HKD" Hnl "HNL" Htg "HTG" Huf "HUF"
    Idr "IDR" Ils "ILS" Inr "INR" Irr "IRR" Isk "ISK" Jmd "JMD" Jpy "JPY" Kes "KES" Kgs "KGS"
    Khr "KHR" Kmf "KMF" Kpw "KPW" Krw "KRW" Kyd "KYD" Kzt "KZT" Lak "LAK" Lbp "LBP" Lkr "LKR"
    Lrd "LRD" Lsl "LSL" Mad "MAD" Mdl "MDL" Mga "MGA" Mkd "MKD" Mmk "MMK" Mnt "MNT" Mop "MOP"
    Mru "MRU" Mur "MUR" Mvr "MVR" Mwk "MWK" Mxn "MXN" Myr "MYR" Mzn "MZN" Nad "NAD" Ngn "NGN"
    Nio "NIO" Nok "NOK" Npr "NPR" Nzd "NZD" Pab "PAB" Pen "PEN" Pgk "PGK" Php "PHP" Pkr "PKR"
    Pln "PLN" Pyg "PYG" Qar "QAR" Ron "RON" Rsd "RSD" Rub "RUB" Rwf "RWF" Sar "SAR" Sbd "SBD"
    Scr "SCR" Sdg "SDG" Sek "SEK" Sgd "SGD" Shp "SHP" Sle "SLE" Sos "SOS" Srd "SRD" Ssp "SSP"
    Stn "STN" Svc "SVC" Syp "SYP" Szl "SZL" Thb "THB" Tjs "TJS" Tmt "TMT" Top "TOP" Try "TRY"
    Ttd "TTD" Twd "TWD" Tzs "TZS" Uah "UAH" Ugx "UGX" Usd "USD" Uyu "UYU" Uzs "UZS" Ves "VES"
    Vnd "VND" Vuv "VUV" Wst "WST" Xaf "XAF" Xcd "XCD" Xcg "XCG" Xof "XOF" Xpf "XPF" Yer "YER"
    Zar "ZAR" Zmw "ZMW" Zwg "ZWG"
}

impl Currency {
    /// Whether it is used with cents. An amount in one without them is still kept in cents.
    pub fn has_cents(self) -> bool {
        use Currency::{
            Bif, Clp, Djf, Gnf, Isk, Jpy, Kmf, Krw, Pyg, Rwf, Ugx, Vnd, Vuv, Xaf, Xof, Xpf,
        };
        !matches!(
            self,
            Bif | Clp
                | Djf
                | Gnf
                | Isk
                | Jpy
                | Kmf
                | Krw
                | Pyg
                | Rwf
                | Ugx
                | Vnd
                | Vuv
                | Xaf
                | Xof
                | Xpf
        )
    }

    /// The closest amount that can be paid in this currency.
    pub fn round(self, cents: i64) -> i64 {
        if self.has_cents() {
            return cents;
        }
        // Dividing by 100 leaves room to multiply again.
        i64::try_from(divide_rounding(i128::from(cents), 100) * 100).unwrap_or(cents)
    }

    /// How it is written where it is the main one. Its code, if it has no sign of its own.
    pub fn sign(self) -> &'static str {
        use Currency::{
            Ars, Bob, Brl, Clp, Cny, Cop, Crc, Cup, Dop, Eur, Gbp, Gtq, Hnl, Jpy, Mxn, Nio, Pab,
            Pen, Pyg, Svc, Usd, Uyu, Ves, Xaf,
        };
        match self {
            Ars | Clp | Cop | Cup | Mxn | Usd | Uyu => "$",
            Bob => "Bs",
            Brl => "R$",
            Cny | Jpy => "¥",
            Crc => "₡",
            Dop => "RD$",
            Eur => "€",
            Gbp => "£",
            Gtq => "Q",
            Hnl => "L",
            Nio => "C$",
            Pab => "B/.",
            Pen => "S/",
            Pyg => "₲",
            Svc => "₡",
            Ves => "Bs.",
            Xaf => "FCFA",
            other => other.code(),
        }
    }

    /// How it is written next to the main one, without being mistaken for it.
    pub fn sign_beside(self, main: Self) -> &'static str {
        match self {
            _ if self == main => self.sign(),
            Self::Usd => "US$",
            Self::Eur => "€",
            Self::Gbp => "£",
            other => other.code(),
        }
    }

    /// To put them in order: the main one, the usual ones and then the rest by code.
    pub fn turn(self, main: Self) -> (u8, Self) {
        let place = match self {
            _ if self == main => 0,
            Self::Usd => 1,
            Self::Eur => 2,
            _ => 3,
        };
        (place, self)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn recognizes_currencies_by_code() {
        for c in Currency::ALL {
            assert_eq!(Currency::from_code(c.code()), Some(*c));
        }
        for unknown in ["usd", "", "BTC", "KWD", "TND", "XXX"] {
            assert_eq!(Currency::from_code(unknown), None, "{unknown}");
        }
    }

    #[test]
    fn a_currency_without_cents_is_rounded_to_the_unit() {
        assert_eq!(Currency::Clp.round(1_250_50), 1_251_00);
        assert_eq!(Currency::Clp.round(-1_250_49), -1_250_00);
        assert_eq!(Currency::Cop.round(1_250_50), 1_250_50);
        assert_eq!(Currency::Jpy.round(crate::money::MAX_AMOUNT) % 100, 0);
    }

    #[test]
    fn the_sign_of_the_main_one_is_not_the_one_of_the_others() {
        assert_eq!(Currency::Cop.sign_beside(Currency::Cop), "$");
        assert_eq!(Currency::Usd.sign_beside(Currency::Cop), "US$");
        assert_eq!(Currency::Usd.sign_beside(Currency::Usd), "$");
        assert_eq!(Currency::Cop.sign_beside(Currency::Usd), "COP");
        assert_eq!(Currency::Sek.sign_beside(Currency::Sek), "SEK");
    }

    #[test]
    fn the_main_one_goes_first_and_then_the_usual_ones() {
        let mut all = [Currency::Ars, Currency::Eur, Currency::Usd, Currency::Mxn, Currency::Cop];
        all.sort_by_key(|c| c.turn(Currency::Mxn));
        assert_eq!(all.map(Currency::code), ["MXN", "USD", "EUR", "ARS", "COP"]);
    }
}
