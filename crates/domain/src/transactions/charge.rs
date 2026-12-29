//! The tax that leaves together with the money.

use crate::money::{Currency, rate::Rate};

/// The tax on what leaves an account, such as the 4x1000 of Colombia.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Charge {
    None,
    Percent(Rate),
    /// Already known: changing the tax does not change what was charged with the one before.
    Known(i64),
}

impl Charge {
    pub(super) fn on(self, amount: i64, currency: Currency) -> i64 {
        match self {
            Self::None => 0,
            Self::Percent(rate) => currency.round(rate.share_of(amount.max(0))),
            Self::Known(tax) => tax,
        }
    }
}
