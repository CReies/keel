//! A transaction is made of entries. Each entry affects a single account.

use crate::money::{Currency, MAX_AMOUNT, rate::Rate, sum};
use serde::{Deserialize, Serialize};
use thiserror::Error;
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum TransactionKind {
    Opening,
    Income,
    Expense,
    Transfer,
    Adjustment,
}

impl TransactionKind {
    pub fn code(self) -> &'static str {
        match self {
            Self::Opening => "opening",
            Self::Income => "income",
            Self::Expense => "expense",
            Self::Transfer => "transfer",
            Self::Adjustment => "adjustment",
        }
    }

    pub fn from_code(code: &str) -> Option<Self> {
        [Self::Opening, Self::Income, Self::Expense, Self::Transfer, Self::Adjustment]
            .into_iter()
            .find(|t| t.code() == code)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum EntryRole {
    Main,
    Gmf,
}

impl EntryRole {
    pub fn code(self) -> &'static str {
        match self {
            Self::Main => "main",
            Self::Gmf => "gmf",
        }
    }
}

/// What the rules need to know about an account.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Account {
    pub id: String,
    pub currency: Currency,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Entry {
    pub account_id: String,
    pub amount: i64,
    pub role: EntryRole,
    pub category_id: Option<String>,
}

/// Portion of a split expense or income. Carries the same sign as the order amount.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export)]
pub struct Split {
    pub category_id: Option<String>,
    pub amount: i64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Order {
    pub kind: TransactionKind,
    /// A transfer is positive. A negative expense or income is a refund.
    /// Openings and adjustments carry the sign with which they affect the account.
    pub amount: i64,
    pub category_id: Option<String>,
    /// Empty, or at least two portions that add up to the amount.
    pub splits: Vec<Split>,
    pub source: Account,
    pub target: Option<Account>,
    /// What reaches the target. Required only if the currencies differ.
    pub to_amount: Option<i64>,
    pub charge: Charge,
}

/// The tax on what leaves an account, such as the 4x1000 of Colombia.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Charge {
    None,
    Percent(Rate),
    /// Already known: changing the tax does not change what was charged with the one before.
    Known(i64),
}

impl Charge {
    fn on(self, amount: i64, currency: Currency) -> i64 {
        match self {
            Self::None => 0,
            Self::Percent(rate) => currency.round(rate.share_of(amount.max(0))),
            Self::Known(tax) => tax,
        }
    }
}

#[derive(Debug, Error, PartialEq, Eq)]
pub enum TransactionError {
    #[error("the amount must be greater than zero")]
    AmountNotPositive,
    #[error("an adjustment cannot be zero")]
    ZeroAdjustment,
    #[error("the amount exceeds the maximum")]
    AmountTooLarge,
    #[error("only an expense or income can be split, into two or more parts")]
    SplitNotAllowed,
    #[error("every split needs an amount")]
    ZeroSplit,
    #[error("the splits must add up to the total")]
    SplitsMismatch,
    #[error("the target account is missing")]
    MissingTarget,
    #[error("only a transfer has a target account")]
    TargetNotAllowed,
    #[error("the source and target accounts must differ")]
    SameAccount,
    #[error("the currencies differ: the amount received is missing")]
    MissingTargetAmount,
    #[error("in the same currency both amounts must match")]
    AmountsMismatch,
}

/// Turns the order into entries that affect the balances.
pub fn compose(order: &Order) -> Result<Vec<Entry>, TransactionError> {
    use TransactionKind::*;

    if order.amount.unsigned_abs() > MAX_AMOUNT.unsigned_abs() {
        return Err(TransactionError::AmountTooLarge);
    }
    match order.kind {
        Adjustment if order.amount == 0 => return Err(TransactionError::ZeroAdjustment),
        Income | Expense if order.amount == 0 => return Err(TransactionError::AmountNotPositive),
        Transfer if order.amount <= 0 => return Err(TransactionError::AmountNotPositive),
        _ => {}
    }
    if order.kind != Transfer && (order.target.is_some() || order.to_amount.is_some()) {
        return Err(TransactionError::TargetNotAllowed);
    }

    validate_splits(order)?;

    let main = |account: &Account, amount| Entry {
        account_id: account.id.clone(),
        amount,
        role: EntryRole::Main,
        category_id: order.category_id.clone(),
    };
    let distribute = |sign: i64| {
        if order.splits.is_empty() {
            return vec![main(&order.source, sign * order.amount)];
        }
        let split = |p: &Split| Entry {
            category_id: p.category_id.clone(),
            ..main(&order.source, sign * p.amount)
        };
        order.splits.iter().map(split).collect()
    };
    let mut entries = match order.kind {
        Opening | Adjustment | Income => distribute(1),
        Expense => distribute(-1),
        Transfer => {
            let target = order.target.as_ref().ok_or(TransactionError::MissingTarget)?;
            if target.id == order.source.id {
                return Err(TransactionError::SameAccount);
            }
            let reaches = arriving_amount(order, target)?;
            vec![main(&order.source, -order.amount), main(target, reaches)]
        }
    };

    let money_leaves = matches!(order.kind, Expense | Transfer);
    let tax = if money_leaves { order.charge.on(order.amount, order.source.currency) } else { 0 };
    if tax > 0 {
        entries.push(Entry {
            account_id: order.source.id.clone(),
            amount: -tax,
            role: EntryRole::Gmf,
            category_id: None,
        });
    }
    Ok(entries)
}

fn validate_splits(order: &Order) -> Result<(), TransactionError> {
    if order.splits.is_empty() {
        return Ok(());
    }
    let splittable = matches!(order.kind, TransactionKind::Expense | TransactionKind::Income);
    if !splittable || order.splits.len() < 2 {
        return Err(TransactionError::SplitNotAllowed);
    }
    if order.splits.iter().any(|p| p.amount == 0) {
        return Err(TransactionError::ZeroSplit);
    }
    if order.splits.iter().any(|p| p.amount.unsigned_abs() > MAX_AMOUNT.unsigned_abs()) {
        return Err(TransactionError::AmountTooLarge);
    }
    match sum(order.splits.iter().map(|p| p.amount)) {
        Ok(total) if total == order.amount => Ok(()),
        _ => Err(TransactionError::SplitsMismatch),
    }
}

fn arriving_amount(order: &Order, target: &Account) -> Result<i64, TransactionError> {
    if target.currency == order.source.currency {
        return match order.to_amount {
            Some(m) if m != order.amount => Err(TransactionError::AmountsMismatch),
            _ => Ok(order.amount),
        };
    }
    match order.to_amount {
        None => Err(TransactionError::MissingTargetAmount),
        Some(m) if m <= 0 => Err(TransactionError::AmountNotPositive),
        Some(m) if m > MAX_AMOUNT => Err(TransactionError::AmountTooLarge),
        Some(m) => Ok(m),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn account(id: &str, currency: Currency) -> Account {
        Account { id: id.into(), currency }
    }

    fn four_per_thousand() -> Charge {
        Charge::Percent(Rate::parse("0.4").unwrap())
    }

    fn order(kind: TransactionKind, amount: i64) -> Order {
        Order {
            kind,
            amount,
            category_id: None,
            splits: vec![],
            source: account("bank", Currency::Cop),
            target: None,
            to_amount: None,
            charge: Charge::None,
        }
    }

    fn amounts(o: &Order) -> Vec<(String, i64, EntryRole)> {
        compose(o).unwrap().into_iter().map(|p| (p.account_id, p.amount, p.role)).collect()
    }

    #[test]
    fn expense_subtracts_and_income_adds() {
        assert_eq!(amounts(&order(TransactionKind::Expense, 500))[0].1, -500);
        assert_eq!(amounts(&order(TransactionKind::Income, 500))[0].1, 500);
    }

    #[test]
    fn a_transfer_in_the_same_currency_adds_up_to_zero() {
        let mut o = order(TransactionKind::Transfer, 70_000_00);
        o.target = Some(account("wallet", Currency::Cop));
        let p = compose(&o).unwrap();
        assert_eq!(p.len(), 2);
        assert_eq!(p.iter().map(|p| p.amount).sum::<i64>(), 0);

        o.to_amount = Some(69_000_00);
        assert_eq!(compose(&o), Err(TransactionError::AmountsMismatch));
    }

    #[test]
    fn gmf_gets_its_own_entry() {
        let mut o = order(TransactionKind::Transfer, 1_000_000_00);
        o.target = Some(account("wallet", Currency::Cop));
        o.charge = four_per_thousand();
        assert_eq!(
            amounts(&o),
            vec![
                ("bank".into(), -1_000_000_00, EntryRole::Main),
                ("wallet".into(), 1_000_000_00, EntryRole::Main),
                ("bank".into(), -4_000_00, EntryRole::Gmf),
            ]
        );
    }

    #[test]
    fn gmf_does_not_apply_to_income() {
        let mut o = order(TransactionKind::Income, 1_000_00);
        o.charge = four_per_thousand();
        assert_eq!(compose(&o).unwrap().len(), 1);
    }

    #[test]
    fn a_tax_already_charged_stays_and_one_without_cents_is_rounded() {
        let mut o = order(TransactionKind::Expense, 1_234_00);
        o.charge = Charge::Known(7_00);
        assert_eq!(amounts(&o)[1], ("bank".into(), -7_00, EntryRole::Gmf));
        o.source.currency = Currency::Clp;
        o.charge = four_per_thousand();
        assert_eq!(amounts(&o)[1].1, -5_00);
    }

    #[test]
    fn converting_currency_requires_the_received_value() {
        let mut o = order(TransactionKind::Transfer, 100_00);
        o.source = account("dollars", Currency::Usd);
        o.target = Some(account("bank", Currency::Cop));
        assert_eq!(compose(&o), Err(TransactionError::MissingTargetAmount));
        o.to_amount = Some(0);
        assert_eq!(compose(&o), Err(TransactionError::AmountNotPositive));
        o.to_amount = Some(347_270_00);
        assert_eq!(amounts(&o)[1].1, 347_270_00);
    }

    #[test]
    fn rejects_incomplete_or_contradictory_orders() {
        assert_eq!(
            compose(&order(TransactionKind::Expense, 0)),
            Err(TransactionError::AmountNotPositive)
        );
        assert_eq!(
            compose(&order(TransactionKind::Adjustment, 0)),
            Err(TransactionError::ZeroAdjustment)
        );
        assert_eq!(
            compose(&order(TransactionKind::Expense, i64::MIN)),
            Err(TransactionError::AmountTooLarge)
        );
        let mut o = order(TransactionKind::Transfer, 100);
        assert_eq!(compose(&o), Err(TransactionError::MissingTarget));
        o.target = Some(o.source.clone());
        assert_eq!(compose(&o), Err(TransactionError::SameAccount));
        o.kind = TransactionKind::Expense;
        assert_eq!(compose(&o), Err(TransactionError::TargetNotAllowed));
    }

    fn split(category: &str, amount: i64) -> Split {
        Split { category_id: Some(category.into()), amount }
    }

    #[test]
    fn a_split_purchase_keeps_the_total() {
        let mut o = order(TransactionKind::Expense, 1_000_000_00);
        // A discount within the purchase subtracts from its own category.
        o.splits =
            vec![split("mercado", 700_000_00), split("aseo", 350_000_00), split("x", -50_000_00)];
        o.charge = four_per_thousand();
        let p = compose(&o).unwrap();
        assert_eq!(p[0].category_id.as_deref(), Some("mercado"));
        assert_eq!(p[2].amount, 50_000_00);
        // The 4x1000 tax is charged once, on the total.
        assert_eq!(p.iter().map(|p| p.amount).sum::<i64>(), -1_004_000_00);
    }

    #[test]
    fn rejects_splits_that_do_not_add_up() {
        let mut o = order(TransactionKind::Expense, 100);
        o.splits = vec![split("a", 100)];
        assert_eq!(compose(&o), Err(TransactionError::SplitNotAllowed));
        o.splits = vec![split("a", 60), split("b", 39)];
        assert_eq!(compose(&o), Err(TransactionError::SplitsMismatch));
        o.splits = vec![split("a", 100), split("b", 0)];
        assert_eq!(compose(&o), Err(TransactionError::ZeroSplit));
        o.splits = vec![split("a", 60), split("b", 40)];
        o.kind = TransactionKind::Adjustment;
        assert_eq!(compose(&o), Err(TransactionError::SplitNotAllowed));
    }

    #[test]
    fn a_refund_adds_to_the_account_and_pays_no_gmf() {
        let mut o = order(TransactionKind::Expense, -80_000_00);
        o.charge = four_per_thousand();
        assert_eq!(amounts(&o), vec![("bank".into(), 80_000_00, EntryRole::Main)]);
    }

    #[test]
    fn openings_and_adjustments_can_subtract() {
        assert_eq!(amounts(&order(TransactionKind::Adjustment, -300))[0].1, -300);
        assert_eq!(amounts(&order(TransactionKind::Opening, -300))[0].1, -300);
    }
}
