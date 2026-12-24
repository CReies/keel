//! Colombian tax on financial transactions: 4 pesos for every 1,000.

use crate::money::divide_rounding;

/// Takes the withdrawn value in cents (positive) and returns the tax in cents.
pub fn calculate(withdrawal: i64) -> i64 {
    let tax = divide_rounding(i128::from(withdrawal.max(0)) * 4, 1000);
    // 0.4% of an i64 always fits in an i64.
    i64::try_from(tax).unwrap_or(i64::MAX)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn charges_four_per_thousand() {
        assert_eq!(calculate(1_000_00), 4_00);
        assert_eq!(calculate(1_250_000_00), 5_000_00);
    }

    #[test]
    fn rounds_to_the_cent() {
        assert_eq!(calculate(1_24), 0);
        assert_eq!(calculate(1_25), 1);
        assert_eq!(calculate(89_900_50), 359_60);
    }

    #[test]
    fn does_not_charge_zero_or_negative_values() {
        assert_eq!(calculate(0), 0);
        assert_eq!(calculate(-500_00), 0);
    }
}
