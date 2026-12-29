//! Units, prices and exchange rates: exact decimals that travel as text.

use crate::money::{AmountOutOfRange, divide_rounding, in_range};
use serde::{Deserialize, Deserializer, Serialize, Serializer, de::Error};
use ts_rs::TS;

const DECIMALS: usize = 8;
const ONE: i64 = 100_000_000;

/// Zero or more, below ten thousand million, with up to eight decimals. Travels as text: "2345.678912".
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, PartialOrd, Ord, Hash, TS)]
#[ts(export, export_to = "shared/", rename = "ExactDecimal", type = "string")]
pub struct Decimal(i64);

impl Decimal {
    pub const ZERO: Self = Self(0);

    pub fn parse(text: &str) -> Option<Self> {
        let clean = text.trim().replace(',', ".");
        let (integer, fraction) = clean.split_once('.').unwrap_or((&clean, ""));
        let digits = |t: &str| t.bytes().all(|b| b.is_ascii_digit());
        let fraction = fraction.trim_end_matches('0');
        if integer.is_empty() || integer.len() > 10 || fraction.len() > DECIMALS {
            return None;
        }
        if !digits(integer) || !digits(fraction) {
            return None;
        }
        format!("{integer}{fraction:0<DECIMALS$}").parse().ok().map(Self)
    }

    pub fn is_zero(self) -> bool {
        self.0 == 0
    }

    pub fn plus(self, other: Self) -> Result<Self, AmountOutOfRange> {
        self.0.checked_add(other.0).map(Self).ok_or(AmountOutOfRange)
    }

    /// `None` if there is not enough.
    pub fn minus(self, other: Self) -> Option<Self> {
        (self.0 >= other.0).then(|| Self(self.0 - other.0))
    }

    /// What this many units are worth at a price, in cents.
    pub fn at_price(self, price: Self) -> Result<i64, AmountOutOfRange> {
        let one = i128::from(ONE);
        in_range(divide_rounding(i128::from(self.0) * i128::from(price.0), one * one / 100))
    }

    /// What each unit cost, for this amount in cents.
    pub fn unit_price(amount: i64, units: Self) -> Option<Self> {
        if units.is_zero() || amount <= 0 {
            return None;
        }
        let one = i128::from(ONE);
        let price = divide_rounding(i128::from(amount) * one * one / 100, i128::from(units.0));
        let max = one * 10_000_000_000;
        i64::try_from(price).ok().filter(|p| *p > 0 && i128::from(*p) < max).map(Self)
    }

    /// Cents of another currency turned into cents of the main one, with this many for each unit.
    pub fn convert(self, cents: i64) -> Result<i64, AmountOutOfRange> {
        in_range(divide_rounding(i128::from(cents) * i128::from(self.0), i128::from(ONE)))
    }

    /// How many of the other currency each unit of this one is. `None` if it is too small to tell.
    pub fn inverse(self) -> Option<Self> {
        if self.is_zero() {
            return None;
        }
        let one = i128::from(ONE);
        let value = divide_rounding(one * one, i128::from(self.0));
        i64::try_from(value).ok().filter(|v| *v > 0).map(Self)
    }

    /// The part of an amount that corresponds to these units out of a total.
    pub fn share_of(self, amount: i64, total: Self) -> i64 {
        if total.is_zero() || self >= total {
            return amount;
        }
        let part = divide_rounding(i128::from(amount) * i128::from(self.0), i128::from(total.0));
        // It is below the amount.
        i64::try_from(part).unwrap_or(amount)
    }
}

impl std::fmt::Display for Decimal {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        let (integer, fraction) = (self.0 / ONE, self.0 % ONE);
        if fraction == 0 {
            return write!(f, "{integer}");
        }
        write!(f, "{integer}.{}", format!("{fraction:0DECIMALS$}").trim_end_matches('0'))
    }
}

impl Serialize for Decimal {
    fn serialize<S: Serializer>(&self, s: S) -> Result<S::Ok, S::Error> {
        s.collect_str(self)
    }
}

impl<'de> Deserialize<'de> for Decimal {
    fn deserialize<D: Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        let text = String::deserialize(d)?;
        Self::parse(&text).ok_or_else(|| D::Error::custom("invalid decimal"))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn d(text: &str) -> Decimal {
        Decimal::parse(text).unwrap()
    }

    #[test]
    fn reads_and_writes_without_losing_a_digit() {
        for (text, expected) in [
            ("2345.678912", "2345.678912"),
            ("3450,9", "3450.9"),
            ("12.50000000", "12.5"),
            ("0.00000001", "0.00000001"),
            ("9999999999.99999999", "9999999999.99999999"),
        ] {
            assert_eq!(d(text).to_string(), expected);
        }
        for text in ["", "-1", "1e5", ".5", "1.123456789", "10000000000", "1.2.3", "NaN"] {
            assert_eq!(Decimal::parse(text), None, "{text}");
        }
    }

    #[test]
    fn values_units_to_the_cent() {
        assert_eq!(d("10").at_price(d("2500")), Ok(25_000_00));
        // 42.631578 × 2345.678912 = 99,999.9934…
        assert_eq!(d("42.631578").at_price(d("2345.678912")), Ok(99_999_99));
        assert_eq!(Decimal::ZERO.at_price(d("9999999999")), Ok(0));
        assert!(d("9999999999").at_price(d("9999999999")).is_err());
    }

    #[test]
    fn turns_a_rate_around() {
        assert_eq!(d("4000").inverse(), Some(d("0.00025")));
        assert_eq!(d("3429.09").inverse(), Some(d("0.00029162")));
        assert_eq!(Decimal::ZERO.inverse(), None);
        assert_eq!(d("9999999999").inverse(), None);
    }

    #[test]
    fn finds_the_price_of_a_purchase() {
        assert_eq!(Decimal::unit_price(25_000_00, d("10")), Some(d("2500")));
        let price = Decimal::unit_price(100_000_00, d("42.631578")).unwrap();
        assert_eq!(d("42.631578").at_price(price), Ok(100_000_00));
        assert_eq!(Decimal::unit_price(100, Decimal::ZERO), None);
        assert_eq!(Decimal::unit_price(0, d("1")), None);
        assert_eq!(Decimal::unit_price(100_000_00, d("0.00000001")), None);
    }

    #[test]
    fn converts_dollars_to_pesos_with_their_sign() {
        assert_eq!(d("3472.7").convert(320_00), Ok(1_111_264_00));
        assert_eq!(d("3472.7").convert(-1), Ok(-34_73));
        assert!(d("9999999999").convert(crate::money::MAX_AMOUNT).is_err());
    }

    #[test]
    fn the_last_units_take_the_whole_remainder() {
        assert_eq!(d("1").share_of(100_00, d("3")), 33_33);
        assert_eq!(d("3").share_of(100_01, d("3")), 100_01);
        assert_eq!(d("0.5").minus(d("0.6")), None);
        assert_eq!(d("0.6").minus(d("0.6")), Some(Decimal::ZERO));
    }
}
