//! Loans given and received. What is owed is the balance of an account; paying is a transfer and
//! only the interest is an expense or income.

use crate::money::divide_rounding;
use crate::money::rate::Rate;
use jiff::{Unit, civil::Date};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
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

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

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
