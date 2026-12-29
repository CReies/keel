//! What a plugin says that the statement of an investment platform says. It is not believed:
//! everything is checked, and whether the cash adds up is calculated here.

use super::holding::{Operation, OperationKind};
use super::platforms::{AssetKind, Platforms};
use crate::money::decimal::Decimal;
use crate::statements::Product;
use crate::statements::reading::{Flaw, MAX_ROWS, amount, check_period, clean, positive, within};
use jiff::{ToSpan, civil::Date};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use thiserror::Error;
use ts_rs::TS;

const MAX_ASSETS: usize = 500;
const MAX_CODE: usize = 40;
const MAX_NAME: usize = 100;

/// What a row of the cash is, besides what each operation moves.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "investments/")]
pub enum CashKind {
    /// Money that comes from an account of the person or goes to one.
    Transfer,
    /// Interest, taxes, custody and anything else.
    Other,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct CashRow {
    #[ts(type = "string")]
    pub date: Date,
    pub description: String,
    /// Signed the way it affects the cash.
    pub amount: i64,
    pub kind: CashKind,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct StatedAsset {
    /// How the platform calls it. It tells it apart within the statement and in the next ones.
    pub code: String,
    pub name: String,
    pub kind: AssetKind,
    /// How many there were at the end, if it says so.
    #[serde(default)]
    pub units: Option<Decimal>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct StatedOperation {
    /// The code of its asset.
    pub asset: String,
    #[ts(type = "string")]
    pub date: Date,
    pub kind: OperationKind,
    #[serde(default)]
    pub units: Decimal,
    /// Before the fee, in cents.
    pub amount: i64,
    #[serde(default)]
    pub fee: i64,
}

impl StatedOperation {
    pub fn operation(&self, fx: Option<Decimal>) -> Operation {
        let Self { date, kind, units, amount, fee, .. } = *self;
        Operation { date, kind, units, amount, fee, fx }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
pub struct ReadInvestments {
    pub platform: Product,
    pub from: Date,
    /// The last day it includes.
    pub to: Date,
    /// Empty if it is not printed.
    #[serde(default)]
    pub opening_cash: Option<i64>,
    #[serde(default)]
    pub final_cash: Option<i64>,
    #[serde(default)]
    pub cash: Vec<CashRow>,
    #[serde(default)]
    pub assets: Vec<StatedAsset>,
    #[serde(default)]
    pub operations: Vec<StatedOperation>,
}

/// The statement of a platform, once it is known to make sense.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct InvestmentStatement {
    pub platform: Product,
    #[ts(type = "string")]
    pub from: Date,
    #[ts(type = "string")]
    pub to: Date,
    pub opening_cash: Option<i64>,
    pub final_cash: Option<i64>,
    pub cash: Vec<CashRow>,
    pub assets: Vec<StatedAsset>,
    pub operations: Vec<StatedOperation>,
    /// Final cash that nothing explains. Zero if it adds up or if it cannot be known.
    pub unexplained: i64,
}

impl InvestmentStatement {
    /// The same review, for one that comes back from a device.
    pub fn check(self, platforms: &Platforms) -> Result<Self, InvestmentFlaw> {
        let Self { platform, from, to, opening_cash, final_cash, cash, assets, operations, .. } =
            self;
        ReadInvestments { platform, from, to, opening_cash, final_cash, cash, assets, operations }
            .check(platforms)
    }
}

/// Why a reading is not taken. Whoever makes the plugin sees it.
#[derive(Debug, Clone, PartialEq, Eq, Error)]
pub enum InvestmentFlaw {
    #[error(transparent)]
    Common(#[from] Flaw),
    #[error("the platform `{0}` is not in plugin.json")]
    UnknownPlatform(String),
    #[error("there are more than {MAX_ASSETS} assets")]
    TooManyAssets,
    #[error("an asset has no code or name, or they are too long: {0}")]
    AssetName(String),
    #[error("the asset `{0}` is twice")]
    AssetTwice(String),
    #[error("an operation is of the asset `{0}`, which is not in `assets`")]
    UnknownAsset(String),
    #[error("the operation of {0} on {1} does not have coherent units, amount and fee")]
    Operation(String, Date),
}

impl ReadInvestments {
    pub fn check(self, platforms: &Platforms) -> Result<InvestmentStatement, InvestmentFlaw> {
        let Self { platform, from, to, opening_cash, final_cash, .. } = self;
        if platforms.get(&platform).is_none() {
            return Err(InvestmentFlaw::UnknownPlatform(platform.code().into()));
        }
        let period = check_period(from, to)?;
        for cents in [opening_cash, final_cash].into_iter().flatten() {
            amount(cents)?;
        }
        if self.cash.len() + self.operations.len() > MAX_ROWS {
            return Err(Flaw::TooManyRows.into());
        }
        let assets = check_assets(self.assets)?;
        let codes: HashSet<&str> = assets.iter().map(|a| a.code.as_str()).collect();
        let check = |o| check_operation(period, &codes, o);
        let operations = self.operations.into_iter().map(check).collect::<Result<Vec<_>, _>>()?;
        let check = |r| check_cash(period, r);
        let cash = self.cash.into_iter().map(check).collect::<Result<Vec<_>, _>>()?;
        let unexplained = unexplained(opening_cash.zip(final_cash), &cash, &operations)?;
        Ok(InvestmentStatement {
            platform,
            from,
            to,
            opening_cash,
            final_cash,
            cash,
            assets,
            operations,
            unexplained,
        })
    }
}

fn check_assets(assets: Vec<StatedAsset>) -> Result<Vec<StatedAsset>, InvestmentFlaw> {
    if assets.len() > MAX_ASSETS {
        return Err(InvestmentFlaw::TooManyAssets);
    }
    let mut seen = HashSet::new();
    let check = |a: StatedAsset| {
        let (code, name) = (clean(&a.code), clean(&a.name));
        let fits = |t: &str, max| !t.is_empty() && t.chars().count() <= max;
        // An operation looks for its asset by the code as it was written.
        if code != a.code || !fits(&code, MAX_CODE) || !fits(&name, MAX_NAME) {
            return Err(InvestmentFlaw::AssetName(code));
        }
        if !seen.insert(code.clone()) {
            return Err(InvestmentFlaw::AssetTwice(code));
        }
        Ok(StatedAsset { code, name, ..a })
    };
    assets.into_iter().map(check).collect()
}

fn check_operation(
    period: (Date, Date),
    assets: &HashSet<&str>,
    o: StatedOperation,
) -> Result<StatedOperation, InvestmentFlaw> {
    if !assets.contains(o.asset.as_str()) {
        return Err(InvestmentFlaw::UnknownAsset(clean(&o.asset)));
    }
    within(period, 366.days(), o.date)?;
    positive(o.amount)?;
    positive(o.fee)?;
    if !o.operation(None).is_complete() {
        return Err(InvestmentFlaw::Operation(clean(&o.asset), o.date));
    }
    Ok(o)
}

fn check_cash(period: (Date, Date), row: CashRow) -> Result<CashRow, InvestmentFlaw> {
    within(period, 366.days(), row.date)?;
    amount(row.amount)?;
    Ok(CashRow { description: clean(&row.description), ..row })
}

fn unexplained(
    balances: Option<(i64, i64)>,
    cash: &[CashRow],
    operations: &[StatedOperation],
) -> Result<i64, Flaw> {
    let operated = operations.iter().map(|o| i128::from(o.operation(None).cash()));
    let moved: Vec<i128> = cash.iter().map(|r| i128::from(r.amount)).chain(operated).collect();
    let limited = |n: i128| {
        let cents = i64::try_from(n).unwrap_or(i64::MAX);
        amount(cents).map(|()| cents)
    };
    limited(moved.iter().map(|n| n.abs()).sum())?;
    let Some((opening, last)) = balances else { return Ok(0) };
    limited(i128::from(last) - i128::from(opening) - moved.iter().sum::<i128>())
}

#[cfg(test)]
mod tests;
