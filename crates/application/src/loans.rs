//! Loans given and received. Each one is an account whose balance is what is owed, so it counts in
//! the net worth like the others. Lending, borrowing and paying are transfers; only the interest is
//! an expense or income.

mod changes;
mod dto;
mod payments;
mod ports;
use changes::{check_amount, check_past};
pub use changes::{create, delete, edit};
pub use dto::*;
pub use payments::{forget, pay, set_interest};
pub use ports::*;

use crate::accounts::{self, Account, AccountBalances, AccountKind};
use crate::error::{AppError, AppResult, ErrorCode};
use jiff::civil::Date;
use keel_domain::loans::{installments_left, interest};
use keel_domain::money::{divide_rounding, rate::Rate, sum};
use keel_domain::transactions::TransactionKind;

fn invalid(code: ErrorCode) -> AppError {
    AppError::Invalid(code)
}

fn terms(c: &(impl LoanReads + ?Sized), id: &str) -> AppResult<Terms> {
    c.loan_terms(id)?.ok_or(AppError::NotFound(ErrorCode::LoanNotFound))
}

/// The payment made most times and, among those, the most recent.
fn usual_payment(movements: &[LoanMovement]) -> Option<i64> {
    let payments = || movements.iter().filter(|m| m.kind == LoanMovementKind::Payment);
    let times = |amount| payments().filter(|m| m.amount == amount).count();
    payments().rev().max_by_key(|m| times(m.amount)).map(|m| m.amount)
}

/// The interest of a month on any balance: that of the rate or, without one, in the proportion of
/// the last payment that had some.
fn monthly_interest(
    annual: Option<Rate>,
    owed: i64,
    movements: &[LoanMovement],
) -> impl Fn(i64) -> i64 {
    let mut before = owed;
    let mut last = (0, 1);
    for m in movements {
        before = match m.kind {
            LoanMovementKind::Payment => before + m.amount - m.interest,
            LoanMovementKind::Disbursement => before - m.amount,
            _ => before,
        };
        if m.interest > 0 && before > 0 {
            last = (m.interest, before);
            break;
        }
    }
    move |balance| match annual {
        Some(rate) => rate.month_of(balance),
        None => i64::try_from(divide_rounding(
            i128::from(balance) * i128::from(last.0),
            i128::from(last.1),
        ))
        .unwrap_or(i64::MAX),
    }
}

pub fn all(c: &(impl LoanReads + AccountBalances + ?Sized), today: Date) -> AppResult<Vec<Loan>> {
    let accounts = accounts::all(c, today)?.into_iter();
    accounts.filter(|a| a.kind == AccountKind::Loan).map(|a| view(c, a, today)).collect()
}

fn one(c: &(impl LoanReads + AccountBalances + ?Sized), id: &str, today: Date) -> AppResult<Loan> {
    terms(c, id)?;
    view(c, accounts::find(c, id, today)?, today)
}

fn view(
    c: &(impl LoanReads + AccountBalances + ?Sized),
    a: Account,
    today: Date,
) -> AppResult<Loan> {
    let t = terms(c, &a.id)?;
    let sign = t.direction.sign();
    let mut movements = vec![];
    let (mut paid, mut total_interest) = (0_i64, 0_i64);

    for f in c.loan_postings(&a.id)? {
        let raises = sign * f.amount;
        let kind = match f.kind {
            Some(TransactionKind::Opening) if raises == 0 => continue,
            Some(TransactionKind::Opening) => LoanMovementKind::Disbursement,
            Some(TransactionKind::Transfer) if raises > 0 => LoanMovementKind::Disbursement,
            Some(TransactionKind::Transfer) => LoanMovementKind::Payment,
            Some(TransactionKind::Adjustment) => LoanMovementKind::Adjustment,
            _ => LoanMovementKind::Interest,
        };
        match kind {
            LoanMovementKind::Payment => paid = sum([paid, -raises])?,
            LoanMovementKind::Interest => total_interest = sum([total_interest, raises])?,
            _ => {}
        }
        // The one of a payment is shown with it.
        if f.included {
            continue;
        }
        movements.push(LoanMovement {
            transaction_id: f.id,
            date: f.date,
            interest: f.interest,
            account_id: f.account,
            amount: if kind == LoanMovementKind::Adjustment { raises } else { raises.abs() },
            kind,
        });
    }
    let owed = sign * a.balance;
    let since = movements.iter().find(|m| m.kind != LoanMovementKind::Adjustment).map(|m| m.date);
    let untouched = {
        let recorded = movements.iter().all(|m| m.kind == LoanMovementKind::Disbursement);
        recorded && movements.len() <= 1 && !c.loan_scheduled(&a.id)?
    };
    let installment = t.installment.or_else(|| usual_payment(&movements));
    let left = installment
        .and_then(|x| installments_left(owed, x, monthly_interest(t.annual, owed, &movements)));
    Ok(Loan {
        installment,
        installment_guessed: t.installment.is_none() && installment.is_some(),
        installments_left: left,
        suggested_interest: match (t.annual, since) {
            (Some(rate), Some(since)) if owed > 0 => interest(owed, rate, since, today),
            _ => None,
        },
        repaid: (paid - total_interest).max(0),
        interest: total_interest,
        owed,
        movements,
        untouched,
        id: a.id,
        version: a.version,
        name: a.name,
        direction: t.direction,
        currency: a.currency,
        archived: a.archived,
        annual: t.annual,
        due: t.due,
    })
}

/// The ones with a date to finish paying, for the calendar.
pub fn dues(c: &(impl LoanReads + AccountBalances + ?Sized), today: Date) -> AppResult<Vec<Loan>> {
    let list = all(c, today)?.into_iter();
    Ok(list.filter(|l| !l.archived && l.due.is_some() && l.owed > 0).collect())
}
