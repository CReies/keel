use super::{
    Loan, LoanBook, LoanEdit, LoanMoney, LoanReads, LoanWrites, NewLoan, Terms, invalid, one,
    payments,
};
use crate::accounts::{self, AccountBalances, AccountKind, AccountWrites, NewAccount};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::{check_date, check_id, check_name};
use crate::language::LanguageReads;
use jiff::civil::Date;
use keel_domain::loans::LoanDirection;
use keel_domain::money::MAX_AMOUNT;

pub(super) fn check_amount(amount: i64) -> AppResult<()> {
    match amount {
        ..=0 => Err(invalid(ErrorCode::AmountNotPositive)),
        a if a > MAX_AMOUNT => Err(invalid(ErrorCode::AmountTooLarge)),
        _ => Ok(()),
    }
}

/// The installment that is saved: zero is none.
fn written(installment: Option<i64>) -> AppResult<Option<i64>> {
    let some = installment.filter(|x| *x != 0);
    some.map(check_amount).transpose()?;
    Ok(some)
}

/// Loans are recorded once the money moved.
pub(super) fn check_past(date: Date, today: Date) -> AppResult<()> {
    check_date(date)?;
    if date > today { Err(invalid(ErrorCode::FutureDate)) } else { Ok(()) }
}

pub fn create(
    c: &(impl LoanBook + AccountWrites + LanguageReads + ?Sized),
    d: NewLoan,
    today: Date,
    now: i64,
) -> AppResult<Loan> {
    let id = check_id(&d.id)?;
    if c.has_account(&id)? {
        return one(c, &id, today);
    }
    let (amount, date) = match &d.money {
        Some(LoanMoney::Existing { transaction_id }) => {
            let m = payments::existing(c, transaction_id, d.direction.sign() < 0)?;
            (m.amount, m.date)
        }
        _ => (d.amount, d.date),
    };
    check_amount(amount)?;
    check_past(date, today)?;
    if let Some(due) = d.due {
        check_date(due)?;
        if due < date {
            return Err(invalid(ErrorCode::InvalidLoan));
        }
    }
    let account = NewAccount {
        id: id.clone(),
        name: d.name,
        kind: AccountKind::Loan,
        currency: d.currency,
        charges_gmf: false,
        // With a movement, it is the transfer that raises what is owed.
        opening_balance: if d.money.is_none() { d.direction.sign() * amount } else { 0 },
        opening_date: date,
    };
    accounts::insert(c, &account, now)?;

    c.add_loan(
        &id,
        &Terms {
            direction: d.direction,
            annual: d.annual,
            due: d.due,
            installment: written(d.installment)?,
        },
    )?;
    if let Some(money) = &d.money {
        let m = payments::Movement {
            loan: &id,
            currency: d.currency,
            // What is borrowed comes in, and what is lent goes out.
            comes_in: d.direction == LoanDirection::Borrowed,
            amount,
            date,
            description: c.language()?.say_with("Préstamo: {}", account.name.trim()),
        };
        payments::move_money(c, money, &m, now)?;
    }

    one(c, &id, today)
}

pub fn edit(
    c: &(impl LoanReads + LoanWrites + AccountBalances + ?Sized),
    id: &str,
    d: LoanEdit,
    today: Date,
) -> AppResult<Loan> {
    let loan = one(c, id, today)?;
    if loan.version != d.version {
        return Err(AppError::Conflict(ErrorCode::LoanChanged));
    }
    if d.archived && loan.owed != 0 {
        return Err(invalid(ErrorCode::LoanPending));
    }
    if let Some(due) = d.due {
        check_date(due)?;
    }
    let name = check_name(&d.name)?;

    c.edit_loan(id, &name, &d)?;
    if d.installment.is_some() {
        c.set_installment(id, written(d.installment)?)?;
    }
    one(c, id, today)
}

/// Only for one created by mistake: with payments it is history, and it is archived instead.
/// The movement that already existed goes back to what it was.
pub fn delete(
    c: &(impl LoanReads + LoanWrites + AccountBalances + ?Sized),
    id: &str,
    version: i64,
    today: Date,
    now: i64,
) -> AppResult<()> {
    let loan = one(c, id, today)?;
    if loan.version != version {
        return Err(AppError::Conflict(ErrorCode::LoanChanged));
    }
    if !loan.untouched {
        return Err(invalid(ErrorCode::LoanHasMovements));
    }
    // Also those that were deleted: importing them again must still recognize them.
    for tx in c.linked_movements(id)? {
        c.detach(id, &tx, now)?;
    }
    c.remove_loan(id)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn a_zero_installment_clears_it_but_a_negative_one_is_rejected() {
        assert_eq!(written(Some(0)).unwrap(), None);
        assert_eq!(written(Some(MAX_AMOUNT)).unwrap(), Some(MAX_AMOUNT));
        assert!(matches!(written(Some(-1)), Err(AppError::Invalid(ErrorCode::AmountNotPositive))));
    }
}
