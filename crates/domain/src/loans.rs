//! Loans given and received. What is owed is the balance of an account; paying is a transfer and
//! only the interest is an expense or income.

use crate::money::divide_rounding;
use crate::money::rate::Rate;
use jiff::{Unit, civil::Date};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "loans/")]
pub enum LoanDirection {
    /// Someone owes it to the user.
    Lent,
    /// The user owes it.
    Borrowed,
}

impl LoanDirection {
    pub fn code(self) -> &'static str {
        match self {
            Self::Lent => "lent",
            Self::Borrowed => "borrowed",
        }
    }

    pub fn from_code(code: &str) -> Option<Self> {
        [Self::Lent, Self::Borrowed].into_iter().find(|d| d.code() == code)
    }

    /// The sign with which what is owed counts in the net worth.
    pub fn sign(self) -> i64 {
        match self {
            Self::Lent => 1,
            Self::Borrowed => -1,
        }
    }
}

/// Interest gathered between two days on what is owed. Only a suggestion: the lender's rules.
/// Without payments for over three years there is nothing sensible to suggest.
pub fn interest(owed: i64, annual: Rate, from: Date, to: Date) -> Option<i64> {
    let days = u32::try_from(from.until((Unit::Day, to)).ok()?.get_days()).ok()?;
    if days > 3 * 365 {
        return None;
    }
    let (factor, one) = annual.factor(days, 365);
    i64::try_from(divide_rounding(i128::from(owed.max(0)) * (factor - one), one)).ok()
}

/// How many equal installments are left to pay what is owed. `interest` is that of a month on a
/// balance. `None` if they would not even cover it, or if it would take a lifetime.
pub fn installments_left(
    owed: i64,
    installment: i64,
    interest: impl Fn(i64) -> i64,
) -> Option<u32> {
    let mut left = owed.max(0);
    for n in 0..=600 {
        // What rounding leaves behind goes with the last one.
        if left < 100 {
            return Some(n);
        }
        let capital = installment.checked_sub(interest(left)).filter(|c| *c > 0)?;
        left = (left - capital).max(0);
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    #[test]
    fn counts_the_installments_left() {
        let free = |_| 0;
        assert_eq!(installments_left(1_000_00, 250_00, free), Some(4));
        assert_eq!(installments_left(1_000_01, 250_00, free), Some(4), "a cent is no installment");
        assert_eq!(installments_left(1_010_00, 250_00, free), Some(5));
        assert_eq!(installments_left(0, 250_00, free), Some(0));
        assert_eq!(installments_left(-5, 250_00, free), Some(0));
        assert_eq!(installments_left(1_000_00, 0, free), None);
        // At 2 % a month, 1,000,000 in 12 installments is 94,559.60.
        let two = |balance: i64| balance / 50;
        assert_eq!(installments_left(1_000_000_00, 94_559_60, two), Some(12));
        assert_eq!(installments_left(1_000_000_00, 20_000_00, two), None, "only the interest");
    }

    #[test]
    fn suggests_the_interest_of_the_days() {
        let rate = Rate::parse("20").unwrap();
        let (from, to) = (date(2027, 3, 15), date(2028, 3, 14));
        assert_eq!(interest(1_000_000_00, rate, from, to), Some(200_000_00));
        assert_eq!(interest(1_000_000_00, rate, from, from), Some(0));
        assert_eq!(interest(1_000_000_00, rate, to, from), None);
        assert_eq!(interest(-1, rate, from, to), Some(0));
        assert_eq!(interest(1, rate, from, date(2037, 3, 14)), None);
        // 1.2^(30/365) − 1 = 1.5098 %
        let month = interest(1_000_000_00, rate, from, date(2027, 4, 14)).unwrap();
        assert!((15_097_00..15_100_00).contains(&month), "{month}");
    }
}
