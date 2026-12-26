use super::{
    Goal, GoalBook, GoalClosingInput, Purchase,
    changes::{invalid, stored},
    fits, one,
};
use crate::accounts;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::{check_date, check_id};
use crate::transactions::{self, Recording, TransactionInput};
use jiff::civil::Date;
use keel_domain::transactions::TransactionKind;

/// Ends a goal, with what was bought or without buying anything. Its money is free again: what was
/// spent already left the account it was paid from.
pub fn close(
    c: &(impl GoalBook + Recording + ?Sized),
    id: &str,
    d: GoalClosingInput,
    today: Date,
    now: i64,
) -> AppResult<Goal> {
    let goal = stored(c, id)?;
    let purchase_id = match &d.purchase {
        Some(Purchase::New { transaction }) => Some(check_id(&transaction.id)?),
        Some(Purchase::Existing { transaction_id }) => Some(transaction_id.clone()),
        None => None,
    };
    if goal.closed_on.is_some() {
        // Closing it twice, or from two devices, is the same as once.
        return if goal.transaction_id == purchase_id {
            one(c, id, today)
        } else {
            Err(AppError::Conflict(ErrorCode::GoalClosed))
        };
    }
    let saved = one(c, id, today)?.saved;
    let recorded = matches!(d.purchase, Some(Purchase::New { .. }));
    let mut date = d.date;
    if let Some(Purchase::New { transaction }) = d.purchase {
        let input =
            TransactionInput { id: purchase_id.clone().unwrap_or_default(), ..*transaction };
        if input.kind != TransactionKind::Expense || input.amount <= 0 {
            return Err(invalid(ErrorCode::TransactionDoesNotMatch));
        }
        transactions::record(c, &input, now)?;
    }
    if let Some(tx) = &purchase_id {
        let (day, currency) = c.purchase(tx)?.ok_or(invalid(ErrorCode::TransactionDoesNotMatch))?;
        if currency != goal.currency.code() {
            return Err(invalid(ErrorCode::TransactionDoesNotMatch));
        }
        date = day;
    }
    check_date(date)?;
    if date > today {
        return Err(invalid(ErrorCode::FutureDate));
    }
    c.finish_goal(id, date, saved, purchase_id.as_deref(), recorded)?;
    one(c, id, today)
}

/// Opens it again and takes back the purchase it recorded. If another goal already took the money
/// of one of its accounts, that place is left out: nothing is assigned twice.
pub fn reopen(c: &(impl GoalBook + ?Sized), id: &str, today: Date, now: i64) -> AppResult<Goal> {
    let goal = stored(c, id)?;
    if goal.closed_on.is_none() {
        return one(c, id, today);
    }
    if let (true, Some(tx)) = (goal.recorded, &goal.transaction_id) {
        c.cancel_purchase(tx, now)?;
    }
    c.reopen_goal(id)?;
    let all = c.goals()?;
    for s in &goal.shares {
        let account = accounts::find(c, &s.account_id, today)?;
        if !fits(&all, id, &account, s.share)? {
            c.release_share(id, &s.account_id)?;
        }
    }
    one(c, id, today)
}
