mod currency;
pub mod decimal;
pub mod rate;

pub use currency::Currency;
use thiserror::Error;

/// Largest integer JavaScript represents without loss. No amount exceeds it.
pub const MAX_AMOUNT: i64 = 9_007_199_254_740_991;

#[derive(Debug, Error, PartialEq, Eq)]
#[error("the amount exceeds the maximum")]
pub struct AmountOutOfRange;

/// Sum with overflow control.
pub fn sum(amounts: impl IntoIterator<Item = i64>) -> Result<i64, AmountOutOfRange> {
    let total: i128 = amounts.into_iter().map(i128::from).sum();
    in_range(total)
}

pub fn in_range(value: i128) -> Result<i64, AmountOutOfRange> {
    match i64::try_from(value) {
        Ok(v) if v.unsigned_abs() <= MAX_AMOUNT.unsigned_abs() => Ok(v),
        _ => Err(AmountOutOfRange),
    }
}

/// Division that rounds half away from zero, as statements do.
pub fn divide_rounding(numerator: i128, divisor: i128) -> i128 {
    let sign = numerator.signum() * divisor.signum();
    let (n, d) = (numerator.abs(), divisor.abs());
    sign * ((n * 2 + d) / (d * 2))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rounds_half_away_from_zero() {
        assert_eq!(divide_rounding(5, 2), 3);
        assert_eq!(divide_rounding(-5, 2), -3);
        assert_eq!(divide_rounding(4, 3), 1);
        assert_eq!(divide_rounding(0, 7), 0);
    }

    #[test]
    fn rejects_sums_javascript_cannot_represent() {
        assert_eq!(sum([MAX_AMOUNT, 0]), Ok(MAX_AMOUNT));
        assert_eq!(sum([MAX_AMOUNT, 1]), Err(AmountOutOfRange));
        assert_eq!(sum([i64::MAX, i64::MAX, i64::MIN]), Err(AmountOutOfRange));
        assert_eq!(sum([]), Ok(0));
    }
}
