//! The money that moves between a loan and the other accounts.

use super::{
    Existing, Loan, LoanBook, LoanInterestInput, LoanMoney, LoanMovement, LoanMovementKind,
    LoanPaymentInput, LoanReads, check_amount, check_past, invalid, one,
};
use crate::accounts;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_id;
use crate::transactions::{self, TransactionInput};
use jiff::{ToSpan, civil::Date};
use keel_domain::loans::LoanDirection;
use keel_domain::money::{Currency, MAX_AMOUNT};
use keel_domain::transactions::TransactionKind;

pub(super) struct Movement<'a> {
    pub loan: &'a str,
    pub currency: Currency,
    /// To the user's account.
    pub comes_in: bool,
    pub amount: i64,
    pub date: Date,
    pub description: String,
}

/// An income or expense, not split nor charged to a card, that can become a transfer with a loan.
pub(super) fn existing(
    c: &(impl LoanReads + ?Sized),
    id: &str,
    comes_in: bool,
) -> AppResult<Existing> {
    c.existing_movement(id, comes_in)?.ok_or(invalid(ErrorCode::TransactionDoesNotMatch))
}

/// Whether a movement of the same account and amount is recorded within a few days.
fn already(
    c: &(impl LoanReads + ?Sized),
    account: &str,
    amount: i64,
    date: Date,
) -> AppResult<Option<String>> {
    let near = |days: i64| date.saturating_add(days.days());
    c.similar_movement(account, amount, near(-5), near(5))
}

/// Records the transfer, or turns into one the movement that already existed. Returns its identifier.
pub(super) fn move_money(
    c: &(impl LoanBook + ?Sized),
    money: &LoanMoney,
    m: &Movement,
    now: i64,
) -> AppResult<String> {
    match money {
        LoanMoney::New { transaction_id, account_id, charges_gmf, repeated } => {
            let id = check_id(transaction_id)?;
            if accounts::for_rules(c, account_id)?.currency != m.currency {
                return Err(invalid(ErrorCode::LoanCurrency));
            }
            let seen = if m.comes_in { m.amount } else { -m.amount };
            if let (false, Some(date)) = (*repeated, already(c, account_id, seen, m.date)?) {
                return Err(AppError::Conflict(ErrorCode::LoanMoneyRecorded { date }));
            }
            let (from, to) = if m.comes_in {
                (m.loan, account_id.as_str())
            } else {
                (account_id.as_str(), m.loan)
            };
            let input = TransactionInput {
                to_account_id: Some(to.to_owned()),
                description: m.description.clone(),
                charges_gmf: *charges_gmf && !m.comes_in,
                ..TransactionInput::new(
                    id.clone(),
                    m.date,
                    TransactionKind::Transfer,
                    from.to_owned(),
                    m.amount,
                )
            };
            transactions::record(c, &input, now)?;

            c.link_movement(&id, m.loan, None)?;
            Ok(id)
        }
        LoanMoney::Existing { transaction_id: id } => {
            let x = existing(c, id, m.comes_in)?;
            if x.currency != m.currency.code() {
                return Err(invalid(ErrorCode::LoanCurrency));
            }
            // The first entry of a transfer is where the money leaves from.
            let own = (x.account.as_str(), if m.comes_in { x.amount } else { -x.amount });
            let other = (m.loan, -own.1);

            let sides = if m.comes_in { [other, own] } else { [own, other] };
            c.convert_movement(id, x.entry, sides, now)?;
            c.link_movement(id, m.loan, Some((&x.was, x.category.as_deref())))?;
            Ok(id.clone())
        }
    }
}

/// The live transfer that lowered what is owed.
fn payment(loan: &Loan, id: &str) -> AppResult<Date> {
    let found = loan.movements.iter().find(|m| m.transaction_id == id);
    found
        .filter(|m| m.kind == LoanMovementKind::Payment)
        .map(|m| m.date)
        .ok_or(AppError::NotFound(ErrorCode::TransactionNotFound))
}

fn check_interest(interest: i64) -> AppResult<()> {
    if (0..=MAX_AMOUNT).contains(&interest) {
        Ok(())
    } else {
        Err(invalid(ErrorCode::AmountNotPositive))
    }
}

/// The interest is charged to the loan itself: the payment covers it and the rest lowers the debt.
fn charge(
    c: &(impl LoanBook + ?Sized),
    loan: &Loan,
    payment: &str,
    date: Date,
    d: &LoanInterestInput,
    now: i64,
) -> AppResult<()> {
    check_interest(d.interest)?;

    c.clear_interest(payment)?;
    if d.interest == 0 {
        return Ok(());
    }
    let id = check_id(&d.interest_id)?;
    let (kind, category) = match loan.direction {
        LoanDirection::Borrowed => (TransactionKind::Expense, "intereses"),
        LoanDirection::Lent => (TransactionKind::Income, "rendimientos"),
    };
    // The user may have deleted or archived it: then it goes without one.
    let usable = c.category(category)?.is_some_and(|cat| !cat.archived);
    let input = TransactionInput {
        category_id: usable.then(|| category.to_owned()),
        description: format!("Intereses: {}", loan.name),
        ..TransactionInput::new(id.clone(), date, kind, loan.id.clone(), d.interest)
    };
    transactions::record(c, &input, now)?;

    c.link_interest(payment, &loan.id, &id)
}

pub fn pay(
    c: &(impl LoanBook + ?Sized),
    id: &str,
    d: LoanPaymentInput,
    today: Date,
    now: i64,
) -> AppResult<Loan> {
    let loan = one(c, id, today)?;
    let tx = match &d.money {
        LoanMoney::New { transaction_id, .. } => check_id(transaction_id)?,
        LoanMoney::Existing { transaction_id } => transaction_id.clone(),
    };
    let lent = |m: &&LoanMovement| m.kind == LoanMovementKind::Disbursement;
    if loan.movements.iter().filter(lent).any(|m| m.transaction_id == tx) {
        return Err(invalid(ErrorCode::TransactionDoesNotMatch));
    }
    // Already recorded: the answer got lost, or it came from two devices.
    if c.has_payment(&tx, id)? {
        return Ok(loan);
    }
    let comes_in = loan.direction == LoanDirection::Lent;
    let (amount, date) = match &d.money {
        LoanMoney::Existing { .. } => {
            let x = existing(c, &tx, comes_in)?;
            (x.amount, x.date)
        }
        LoanMoney::New { .. } => (d.amount, d.date),
    };
    check_amount(amount)?;
    check_interest(d.interest)?;
    check_past(date, today)?;
    if amount - d.interest > loan.owed {
        return Err(invalid(ErrorCode::LoanOverpaid));
    }
    let m = Movement {
        loan: id,
        currency: loan.currency,
        comes_in,
        amount,
        date,
        description: format!("Abono: {}", loan.name),
    };
    move_money(c, &d.money, &m, now)?;
    let interest = LoanInterestInput { interest: d.interest, interest_id: d.interest_id };
    charge(c, &loan, &tx, date, &interest, now)?;

    one(c, id, today)
}

/// Says how much of a payment was interest. Also for one recorded from the schedules.
pub fn set_interest(
    c: &(impl LoanBook + ?Sized),
    id: &str,
    tx: &str,
    d: LoanInterestInput,
    today: Date,
    now: i64,
) -> AppResult<Loan> {
    let loan = one(c, id, today)?;
    charge(c, &loan, tx, payment(&loan, tx)?, &d, now)?;
    one(c, id, today)
}

/// Undoes a payment with its interest. A movement that already existed goes back to what it was.
pub fn forget(
    c: &(impl LoanBook + ?Sized),
    id: &str,
    tx: &str,
    today: Date,
    now: i64,
) -> AppResult<Loan> {
    let loan = one(c, id, today)?;
    payment(&loan, tx)?;
    if !c.detach(id, tx, now)? {
        c.forget_payment(tx, now)?;
    }
    one(c, id, today)
}
