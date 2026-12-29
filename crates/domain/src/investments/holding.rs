//! Funds and stocks: what is held, what it cost and what it has gained. The cost is the average.

use crate::money::decimal::Decimal;
use crate::money::{AmountOutOfRange, sum};
use jiff::civil::Date;
use serde::{Deserialize, Serialize};
use thiserror::Error;
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "investments/")]
pub enum OperationKind {
    /// Also a contribution to a fund. With an amount of zero, units received for free.
    Buy,
    Dividend,
    /// Also a withdrawal from a fund.
    Sell,
}

impl OperationKind {
    pub fn code(self) -> &'static str {
        match self {
            Self::Buy => "buy",
            Self::Dividend => "dividend",
            Self::Sell => "sell",
        }
    }

    pub fn from_code(code: &str) -> Option<Self> {
        [Self::Buy, Self::Dividend, Self::Sell].into_iter().find(|k| k.code() == code)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Operation {
    pub date: Date,
    pub kind: OperationKind,
    pub units: Decimal,
    /// Before the fee, in cents.
    pub amount: i64,
    /// Commission, or what was withheld from a dividend.
    pub fee: i64,
    /// Pesos for each unit of the currency that day. Not needed in pesos.
    pub fx: Option<Decimal>,
}

#[derive(Debug, Error, PartialEq, Eq)]
pub enum HoldingError {
    #[error("the operation needs units and a coherent amount")]
    Incomplete,
    #[error("on {0} more is sold than what is held")]
    NotEnoughUnits(Date),
    #[error("the amount exceeds the maximum")]
    OutOfRange,
}

impl From<AmountOutOfRange> for HoldingError {
    fn from(_: AmountOutOfRange) -> Self {
        Self::OutOfRange
    }
}

impl Operation {
    pub(super) fn is_complete(&self) -> bool {
        let money = self.amount >= 0 && self.fee >= 0;
        money
            && match self.kind {
                OperationKind::Buy => !self.units.is_zero(),
                OperationKind::Sell => !self.units.is_zero() && self.fee <= self.amount,
                OperationKind::Dividend => {
                    self.units.is_zero() && self.amount > 0 && self.fee <= self.amount
                }
            }
    }

    /// What it adds to the cash of its account.
    pub fn cash(&self) -> i64 {
        match self.kind {
            OperationKind::Buy => -self.amount.saturating_add(self.fee),
            OperationKind::Dividend | OperationKind::Sell => self.amount - self.fee,
        }
    }
}

/// A gain in pesos, split between what the asset did and what the currency did.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct LocalGain {
    pub asset: i64,
    pub currency: i64,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct Position {
    pub units: Decimal,
    /// Of the units still held, with their commissions.
    pub cost: i64,
    pub realized: i64,
    pub dividends: i64,
    /// In pesos. `None` if the exchange rate of an operation is missing.
    pub local: Option<LocalPosition>,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct LocalPosition {
    pub cost: i64,
    pub gain: LocalGain,
}

/// Goes through the operations in order of date. Within a day, what comes in goes first.
pub fn position(operations: &[Operation]) -> Result<Position, HoldingError> {
    let mut sorted: Vec<&Operation> = operations.iter().collect();
    sorted.sort_by_key(|o| (o.date, o.kind));
    let mut p = Position { local: Some(LocalPosition::default()), ..Position::default() };
    for o in sorted {
        if !o.is_complete() {
            return Err(HoldingError::Incomplete);
        }
        // Once a rate is missing, the figures in pesos can no longer be known.
        let mut local = p.local.zip(o.fx);
        match o.kind {
            OperationKind::Buy => {
                let paid = sum([o.amount, o.fee])?;
                p.units = p.units.plus(o.units)?;
                p.cost = sum([p.cost, paid])?;
                if let Some((l, fx)) = &mut local {
                    l.cost = sum([l.cost, fx.convert(paid)?])?;
                }
            }
            OperationKind::Sell => {
                let left = p.units.minus(o.units).ok_or(HoldingError::NotEnoughUnits(o.date))?;
                let cost = o.units.share_of(p.cost, p.units);
                let gain = o.cash() - cost;
                if let Some((l, fx)) = &mut local {
                    let local_cost = o.units.share_of(l.cost, p.units);
                    l.cost -= local_cost;
                    l.gain.asset = sum([l.gain.asset, fx.convert(gain)?])?;
                    l.gain.currency = sum([l.gain.currency, fx.convert(cost)?, -local_cost])?;
                }
                p.units = left;
                p.cost -= cost;
                p.realized = sum([p.realized, gain])?;
            }
            OperationKind::Dividend => {
                p.dividends = sum([p.dividends, o.cash()])?;
                if let Some((l, fx)) = &mut local {
                    l.gain.asset = sum([l.gain.asset, fx.convert(o.cash())?])?;
                }
            }
        }
        p.local = local.map(|(l, _)| l);
    }
    Ok(p)
}

impl Position {
    /// Without a price it is worth what it cost.
    pub fn value(&self, price: Option<Decimal>) -> Result<i64, AmountOutOfRange> {
        price.map_or(Ok(self.cost), |price| self.units.at_price(price))
    }

    /// Everything gained in pesos since the beginning, at today's price and exchange rate.
    pub fn local_gain(
        &self,
        value: i64,
        fx: Decimal,
    ) -> Result<Option<LocalGain>, AmountOutOfRange> {
        let Some(l) = self.local else { return Ok(None) };
        Ok(Some(LocalGain {
            asset: sum([l.gain.asset, fx.convert(value - self.cost)?])?,
            currency: sum([l.gain.currency, fx.convert(self.cost)?, -l.cost])?,
        }))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::money::MAX_AMOUNT;
    use jiff::civil::date;

    fn d(text: &str) -> Decimal {
        Decimal::parse(text).unwrap()
    }

    fn op(day: i8, kind: OperationKind, units: &str, amount: i64, fee: i64) -> Operation {
        Operation { date: date(2027, 1, day), kind, units: d(units), amount, fee, fx: None }
    }

    use OperationKind::{Buy, Dividend, Sell};

    #[test]
    fn averages_the_cost_with_its_commissions() {
        let p = position(&[
            op(1, Buy, "10", 100_000_00, 5_000_00),
            op(2, Buy, "30", 420_000_00, 5_000_00),
        ])
        .unwrap();
        assert_eq!((p.units, p.cost), (d("40"), 530_000_00));
        assert_eq!(p.value(Some(d("15000"))), Ok(600_000_00));
        assert_eq!(p.value(None), Ok(530_000_00));
    }

    #[test]
    fn selling_realizes_only_its_part() {
        let ops = [
            op(1, Buy, "10", 100_000_00, 0),
            op(5, Sell, "4", 60_000_00, 1_000_00),
            op(9, Dividend, "0", 2_000_00, 200_00),
        ];
        let p = position(&ops).unwrap();
        assert_eq!((p.units, p.cost), (d("6"), 60_000_00));
        assert_eq!((p.realized, p.dividends), (19_000_00, 1_800_00));
        assert_eq!(ops.iter().map(Operation::cash).sum::<i64>(), -39_200_00);
    }

    #[test]
    fn selling_everything_leaves_no_cents_behind() {
        let p = position(&[
            op(1, Buy, "3", 100_00, 0),
            op(2, Sell, "1", 40_00, 0),
            op(3, Sell, "1", 40_00, 0),
            op(4, Sell, "1", 40_00, 0),
        ])
        .unwrap();
        assert_eq!((p.units, p.cost, p.realized), (Decimal::ZERO, 0, 20_00));
    }

    #[test]
    fn never_sells_what_it_did_not_have_that_day() {
        let late = [op(1, Sell, "1", 10_00, 0), op(2, Buy, "1", 10_00, 0)];
        assert_eq!(position(&late), Err(HoldingError::NotEnoughUnits(date(2027, 1, 1))));
        // On the same day the order they were typed in does not matter.
        assert!(position(&[op(1, Sell, "1", 10_00, 0), op(1, Buy, "1", 10_00, 0)]).is_ok());
    }

    #[test]
    fn free_units_lower_the_average() {
        let p = position(&[op(1, Buy, "10", 100_000_00, 0), op(2, Buy, "10", 0, 0)]).unwrap();
        assert_eq!((p.units, p.cost), (d("20"), 100_000_00));
    }

    #[test]
    fn splits_the_gain_between_the_asset_and_the_currency() {
        let at = |mut o: Operation, fx: &str| {
            o.fx = Some(d(fx));
            o
        };
        let buy = at(op(1, Buy, "1", 100_00, 0), "4000");
        let p = position(&[buy]).unwrap();
        // It goes up ten dollars and the dollar goes down 500 pesos.
        let gain = p.local_gain(110_00, d("3500")).unwrap().unwrap();
        assert_eq!(gain, LocalGain { asset: 35_000_00, currency: -50_000_00 });
        // Both parts add up to what it is worth today minus what it cost, in pesos.
        assert_eq!(gain.asset + gain.currency, 110 * 3_500_00 - 400_000_00);

        // Sold at that same moment, the gain is the same.
        let sold = position(&[buy, at(op(9, Sell, "1", 110_00, 0), "3500")]).unwrap();
        assert_eq!(sold.local_gain(0, d("9999")), Ok(Some(gain)));

        // Without the rate of a purchase, it is not made up.
        let unknown = position(&[buy, op(3, Buy, "1", 100_00, 0)]).unwrap();
        assert_eq!(unknown.local_gain(200_00, d("3500")), Ok(None));
        assert_eq!(unknown.cost, 200_00);
    }

    #[test]
    fn rejects_incomplete_operations() {
        for o in [
            op(1, Buy, "0", 100, 0),
            op(1, Buy, "1", -1, 0),
            op(1, Buy, "1", 100, -1),
            op(1, Dividend, "1", 100, 0),
            op(1, Dividend, "0", 0, 0),
            op(1, Dividend, "0", 100, 101),
        ] {
            assert_eq!(position(&[o]), Err(HoldingError::Incomplete), "{o:?}");
        }
        let huge = [op(1, Buy, "1", MAX_AMOUNT, 1)];
        assert_eq!(position(&huge), Err(HoldingError::OutOfRange));
    }
}
