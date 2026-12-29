//! Interest rates in exact arithmetic: no floating point.

use crate::money::divide_rounding;
use jiff::civil::Date;
use serde::{Deserialize, Deserializer, Serialize, Serializer, de::Error};
use ts_rs::TS;

/// Fixed-point unit: fifteen decimals. Two factors below ten still fit in an `i128`.
const ONE: i128 = 1_000_000_000_000_000;
/// One percent, in the ten-thousandths a rate is stored with.
const PERCENT: u32 = 10_000;

/// An effective annual rate, in percent with four decimals. Travels as text: "24.68".
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, TS)]
#[ts(export, export_to = "shared/", type = "string")]
pub struct Rate(u32);

impl Rate {
    /// 1,000 % a year. Anything above is a typing mistake.
    const MAX: u32 = 1_000 * PERCENT;

    pub fn parse(text: &str) -> Option<Self> {
        let clean = text.trim().trim_end_matches('%').trim_end().replace(',', ".");
        let (integer, fraction) = clean.split_once('.').unwrap_or((&clean, ""));
        let digits = |t: &str| t.bytes().all(|b| b.is_ascii_digit());
        let fraction = fraction.trim_end_matches('0');
        if integer.is_empty() || integer.len() > 4 || fraction.len() > 4 {
            return None;
        }
        if !digits(integer) || !digits(fraction) {
            return None;
        }
        let value = format!("{integer}{fraction:0<4}").parse().ok()?;
        (value <= Self::MAX).then_some(Self(value))
    }

    /// From the monthly rate statements print, "1,97 %".
    pub fn from_monthly(monthly: Self) -> Self {
        // 25 % a month is already above the maximum, and larger powers would not fit.
        let monthly = monthly.min(Self(25 * PERCENT));
        let yearly = power(ONE + monthly.fixed(), 12) - ONE;
        let value = divide_rounding(yearly * 100 * i128::from(PERCENT), ONE);
        Self(u32::try_from(value).unwrap_or(Self::MAX).min(Self::MAX))
    }

    pub fn is_zero(self) -> bool {
        self.0 == 0
    }

    fn fixed(self) -> i128 {
        i128::from(self.0) * ONE / (100 * i128::from(PERCENT))
    }

    /// `(1 + EA)^(1/12) − 1`, in fixed point.
    fn monthly(self) -> i128 {
        root(ONE + self.fixed(), 12) - ONE
    }

    fn daily(self) -> i128 {
        root(ONE + self.fixed(), 365) - ONE
    }

    /// `(1 + EA)^(days/base)` and the unit it is expressed in. Whole years are exact.
    pub(crate) fn factor(self, days: u32, base: u32) -> (i128, i128) {
        let yearly = ONE + self.fixed();
        let rest = days % base;
        let part = if rest == 0 { ONE } else { power(root(yearly, base), rest) };
        (times(power(yearly, days / base), part), ONE)
    }

    /// This percentage of an amount.
    pub fn share_of(self, amount: i64) -> i64 {
        small(divide_rounding(i128::from(amount) * self.fixed(), ONE))
    }

    /// Like `share_of`, but never rounds up: the parts of an amount cannot add up to more than it.
    pub(crate) fn part_of(self, amount: i64) -> i64 {
        small(i128::from(amount) * i128::from(self.0) / (100 * i128::from(PERCENT)))
    }

    /// Whether several of them add up to more than everything.
    pub fn exceed_whole(rates: impl IntoIterator<Item = Self>) -> bool {
        rates.into_iter().map(|r| u64::from(r.0)).sum::<u64>() > u64::from(100 * PERCENT)
    }

    /// One month of interest on a capital, in cents.
    pub fn month_of(self, capital: i64) -> i64 {
        small(divide_rounding(i128::from(capital) * self.monthly(), ONE))
    }

    /// Interest of a sum of daily balances, with the month taken as thirty days, as banks do.
    pub fn days_of(self, daily_balances: i128) -> i64 {
        small(divide_rounding(daily_balances * self.monthly(), ONE * 30))
    }

    /// Late interest of a sum of overdue daily balances.
    pub fn late_days_of(self, daily_balances: i128) -> i64 {
        small(divide_rounding(daily_balances * self.daily(), ONE))
    }
}

fn small(value: i128) -> i64 {
    i64::try_from(value).unwrap_or(i64::MAX)
}

fn times(a: i128, b: i128) -> i128 {
    (a * b + ONE / 2) / ONE
}

fn power(base: i128, exponent: u32) -> i128 {
    let (mut result, mut base, mut left) = (ONE, base, exponent);
    while left > 0 {
        if left & 1 == 1 {
            result = times(result, base);
        }
        left >>= 1;
        if left > 0 {
            base = times(base, base);
        }
    }
    result
}

/// The number that multiplied by itself `n` times gives `value`, which is at least one.
fn root(value: i128, n: u32) -> i128 {
    let (mut low, mut high) = (ONE, value);
    while low < high {
        let middle = (low + high) / 2;
        if reaches(middle, n, value) { high = middle } else { low = middle + 1 }
    }
    low
}

/// Whether `base^n` reaches `value`. Stops as soon as it does, so it never overflows.
fn reaches(base: i128, n: u32, value: i128) -> bool {
    let mut result = ONE;
    for _ in 0..n {
        result = times(result, base);
        if result >= value {
            return true;
        }
    }
    false
}

impl std::fmt::Display for Rate {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        let (integer, fraction) = (self.0 / PERCENT, self.0 % PERCENT);
        if fraction == 0 {
            return write!(f, "{integer}");
        }
        write!(f, "{integer}.{}", format!("{fraction:04}").trim_end_matches('0'))
    }
}

impl Serialize for Rate {
    fn serialize<S: Serializer>(&self, s: S) -> Result<S::Ok, S::Error> {
        s.collect_str(self)
    }
}

impl<'de> Deserialize<'de> for Rate {
    fn deserialize<D: Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        let text = String::deserialize(d)?;
        Self::parse(&text).ok_or_else(|| D::Error::custom("invalid rate"))
    }
}

/// A rate and the day it started to apply.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "shared/")]
pub struct DatedRate {
    #[ts(type = "string")]
    pub from: Date,
    pub annual: Rate,
}

/// The one in force on a date. Before the first one known, that first one.
pub fn in_force(history: &[DatedRate], date: Date) -> Option<Rate> {
    history
        .iter()
        .filter(|r| r.from <= date)
        .max_by_key(|r| r.from)
        .or_else(|| history.iter().min_by_key(|r| r.from))
        .map(|r| r.annual)
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    fn rate(text: &str) -> Rate {
        Rate::parse(text).unwrap()
    }

    #[test]
    fn reads_and_writes_exact_percentages() {
        for (text, expected) in [("25", "25"), ("24,68", "24.68"), (" 1.2345 % ", "1.2345")] {
            assert_eq!(rate(text).to_string(), expected);
        }
        assert_eq!(rate("25.0000"), rate("25"));
        for text in ["", "-1", "1.23456", "2000", "abc", "1.2.3", ".5"] {
            assert_eq!(Rate::parse(text), None, "{text}");
        }
    }

    #[test]
    fn a_month_at_25_a_year() {
        assert_eq!(rate("25").month_of(300_000_00), 5_630_78);
        assert_eq!(rate("0").month_of(300_000_00), 0);
        assert_eq!(rate("1000").month_of(0), 0);
    }

    #[test]
    fn four_per_thousand_is_exact_to_the_cent() {
        for (amount, tax) in [
            (0, 0),
            (1_24, 0),
            (1_25, 1),
            (1_000_00, 4_00),
            (89_900_50, 359_60),
            (1_250_000_00, 5_000_00),
        ] {
            assert_eq!(rate("0.4").share_of(amount), tax, "{amount}");
        }
    }

    #[test]
    fn twelve_months_make_the_year() {
        // 1 % a month is 12.6825 % a year, and back.
        let yearly = Rate::from_monthly(rate("1"));
        assert_eq!(yearly.to_string(), "12.6825");
        assert_eq!(yearly.month_of(1_000_000_00), 10_000_00);
    }

    #[test]
    fn counts_days_over_a_month_of_thirty() {
        let yearly = Rate::from_monthly(rate("1.5"));
        let capital: i128 = 200_000_00;
        assert_eq!(yearly.days_of(capital * 30), 3_000_00);
        assert_eq!(yearly.days_of(capital * 4), 400_00);
        assert_eq!(yearly.late_days_of(0), 0);
        // 365 days of simple late interest stay below the yearly rate, which compounds.
        let late = rate("25").late_days_of(capital * 365);
        assert!(late > 44_000_00 && late < 50_000_00);
    }

    #[test]
    fn the_largest_amounts_do_not_overflow() {
        let max = crate::money::MAX_AMOUNT;
        assert!(rate("1000").month_of(max) > 0);
        assert!(rate("1000").days_of(i128::from(max) * 31) > 0);
        assert_eq!(Rate::from_monthly(rate("900")), Rate(Rate::MAX));
    }

    #[test]
    fn picks_the_rate_in_force() {
        let h = [
            DatedRate { from: date(2027, 3, 1), annual: rate("26") },
            DatedRate { from: date(2027, 1, 1), annual: rate("25") },
        ];
        assert_eq!(in_force(&h, date(2027, 2, 28)), Some(rate("25")));
        assert_eq!(in_force(&h, date(2027, 3, 1)), Some(rate("26")));
        assert_eq!(in_force(&h, date(2020, 1, 1)), Some(rate("25")));
        assert_eq!(in_force(&[], date(2027, 1, 1)), None);
    }
}
