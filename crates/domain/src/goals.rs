//! Goals: money that stays where it is and is set aside for something. Each peso has one use.

use crate::money::divide_rounding;
use crate::money::rate::Rate;
use jiff::{Unit, civil::Date};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// What a goal takes from an account.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(tag = "by", rename_all = "lowercase")]
#[ts(export, export_to = "goals/")]
pub enum Share {
    Amount {
        amount: i64,
    },
    /// Of what the account is worth each day.
    Percent {
        percent: Rate,
    },
}

impl Share {
    pub fn is_valid(self) -> bool {
        match self {
            Self::Amount { amount } => amount > 0 && amount <= crate::money::MAX_AMOUNT,
            Self::Percent { percent } => !percent.is_zero() && !Rate::exceed_whole([percent]),
        }
    }

    /// What it asks for, whether or not it is there.
    pub fn wanted(self, value: i64) -> i64 {
        match self {
            Self::Amount { amount } => amount,
            Self::Percent { percent } => percent.part_of(value.max(0)),
        }
    }
}

/// Hands out what an account is worth, in order. If it is not enough, the last ones go without:
/// what is handed out never exceeds what there is.
pub fn hand_out(value: i64, shares: impl IntoIterator<Item = Share>) -> Vec<i64> {
    let mut left = value.max(0);
    shares
        .into_iter()
        .map(|s| {
            let covered = s.wanted(value).clamp(0, left);
            left -= covered;
            covered
        })
        .collect()
}

/// What to save each month to arrive on time, rounded up to a whole unit. Counts whole months, so
/// it is never too little. On the last month, or past the date, it is everything that is missing.
pub fn monthly_saving(missing: i64, today: Date, deadline: Date) -> i64 {
    if missing <= 0 {
        return 0;
    }
    let months = today.until((Unit::Month, deadline)).map_or(0, |s| s.get_months()).max(1);
    let divisor = i128::from(months) * 100;
    let units = (i128::from(missing) + divisor - 1) / divisor;
    i64::try_from(units * 100).unwrap_or(missing).min(missing)
}

/// How many months of expenses a fund covers, in tenths.
pub fn months_covered(saved: i64, monthly: i64) -> Option<i64> {
    (monthly > 0)
        .then(|| divide_rounding(i128::from(saved) * 10, i128::from(monthly)))
        .and_then(|tenths| i64::try_from(tenths).ok())
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    fn amount(amount: i64) -> Share {
        Share::Amount { amount }
    }
    fn percent(text: &str) -> Share {
        Share::Percent { percent: Rate::parse(text).unwrap() }
    }

    #[test]
    fn hands_out_amounts_and_percentages() {
        assert_eq!(
            hand_out(1_000_000_00, [percent("25"), amount(300_000_00)]),
            [250_000_00, 300_000_00]
        );
        // The percentage follows the account; the amount does not.
        assert_eq!(
            hand_out(2_000_000_00, [percent("25"), amount(300_000_00)]),
            [500_000_00, 300_000_00]
        );
    }

    #[test]
    fn the_last_ones_go_without_when_the_account_falls() {
        assert_eq!(hand_out(100, [amount(70), amount(50), amount(10)]), [70, 30, 0]);
        assert_eq!(hand_out(0, [amount(70), percent("100")]), [0, 0]);
        assert_eq!(hand_out(-500, [amount(70), percent("100")]), [0, 0]);
    }

    #[test]
    fn no_cent_is_ever_handed_out_twice() {
        let shares = [
            percent("33.3333"),
            amount(7),
            percent("33.3333"),
            amount(1),
            percent("33.3334"),
            percent("0.0001"),
            amount(crate::money::MAX_AMOUNT),
        ];
        for value in (-3..2_000).chain([999_999_999_99, crate::money::MAX_AMOUNT]) {
            for skip in 0..shares.len() {
                let covered = hand_out(value, shares.into_iter().cycle().skip(skip).take(12));
                assert!(covered.iter().all(|c| *c >= 0));
                assert!(
                    covered.iter().map(|c| i128::from(*c)).sum::<i128>() <= value.max(0).into()
                );
            }
        }
        // Three thirds of a cent more than a multiple: rounding never invents one.
        assert_eq!(hand_out(100, [percent("50.5"), percent("49.5")]), [50, 49]);
    }

    #[test]
    fn rejects_impossible_shares() {
        for s in [amount(0), amount(-1), percent("0"), percent("100.0001")] {
            assert!(!s.is_valid(), "{s:?}");
        }
        assert!(percent("100").is_valid());
        assert!(!Rate::exceed_whole([Rate::parse("60").unwrap(), Rate::parse("40").unwrap()]));
        assert!(Rate::exceed_whole([Rate::parse("60").unwrap(), Rate::parse("40.0001").unwrap()]));
    }

    #[test]
    fn saves_enough_each_month() {
        let from = date(2027, 3, 15);
        assert_eq!(monthly_saving(1_200_000_00, from, date(2028, 3, 15)), 100_000_00);
        // Eleven whole months, not twelve.
        assert_eq!(monthly_saving(1_100_000_00, from, date(2028, 3, 14)), 100_000_00);
        assert_eq!(monthly_saving(100_00, from, date(2027, 6, 15)), 34_00);
        assert_eq!(monthly_saving(100_50, from, date(2027, 3, 20)), 100_50);
        assert_eq!(monthly_saving(100_00, from, date(2027, 1, 1)), 100_00);
        assert_eq!(monthly_saving(0, from, date(2028, 3, 15)), 0);
        assert_eq!(monthly_saving(-5, from, date(2028, 3, 15)), 0);
        // From the 31st to a short month.
        assert_eq!(monthly_saving(200_00, date(2027, 1, 31), date(2027, 3, 31)), 100_00);
    }

    #[test]
    fn says_how_long_a_fund_lasts() {
        assert_eq!(months_covered(5_000_000_00, 2_000_000_00), Some(25));
        assert_eq!(months_covered(5_000_000_00, 0), None);
    }
}
