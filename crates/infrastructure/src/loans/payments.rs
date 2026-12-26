//! The money that moves between a loan and the other accounts.

use super::{
    Loan, LoanMoney, LoanMovement, LoanMovementKind, already, check_amount, check_past, invalid,
    one,
};
use crate::AppState;
use crate::accounts;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::prices::stored_date;
use crate::sqlite::Sqlite;
use crate::web::JsonBody;
use axum::{Json, extract::Path};
use jiff::civil::Date;
use keel_application::input::check_id;
use keel_application::transactions::{self, TransactionInput};
use keel_domain::loans::LoanDirection;
use keel_domain::money::{Currency, MAX_AMOUNT};
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, OptionalExtension, params};
use serde::Deserialize;
use ts_rs::TS;

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct LoanPaymentInput {
    pub money: LoanMoney,
    /// Everything that was paid. With an existing movement, they are those of the movement.
    pub amount: i64,
    #[ts(type = "string")]
    pub date: Date,
    /// The part that is interest, and the identifier of its transaction.
    pub interest: i64,
    pub interest_id: String,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct LoanInterestInput {
    /// Zero takes it away.
    pub interest: i64,
    pub interest_id: String,
}

pub(super) struct Movement<'a> {
    pub loan: &'a str,
    pub currency: Currency,
    /// To the user's account.
    pub comes_in: bool,
    pub amount: i64,
    pub date: Date,
    pub description: String,
}

pub(super) struct Existing {
    entry: i64,
    account: String,
    currency: String,
    was: String,
    category: Option<String>,
    pub amount: i64,
    pub date: Date,
}

/// An income or expense, not split nor charged to a card, that can become a transfer with a loan.
pub(super) fn existing(c: &Connection, id: &str, comes_in: bool) -> ApiResult<Existing> {
    let row = c
        .prepare_cached(
            "SELECT p.id, p.account_id, a.currency, m.kind, p.category_id, p.amount, m.date
             FROM transactions m
             JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
             JOIN accounts a ON a.id = p.account_id
             WHERE m.id = ?1 AND m.deleted_at IS NULL AND m.kind = ?2 AND a.role <> 'card'
               AND (p.amount > 0) = ?3
               AND NOT EXISTS (SELECT 1 FROM loans WHERE account_id = p.account_id)
               AND (SELECT count(*) FROM entries x
                    WHERE x.transaction_id = m.id AND x.role = 'main') = 1",
        )?
        .query_row(params![id, if comes_in { "income" } else { "expense" }, comes_in], |f| {
            let x = Existing {
                entry: f.get(0)?,
                account: f.get(1)?,
                currency: f.get(2)?,
                was: f.get(3)?,
                category: f.get(4)?,
                amount: f.get::<_, i64>(5)?.abs(),
                date: Date::ZERO,
            };
            Ok((x, f.get::<_, String>(6)?))
        })
        .optional()?;
    let (x, date) = row.ok_or(invalid(ErrorCode::TransactionDoesNotMatch))?;
    Ok(Existing { date: stored_date(&date)?, ..x })
}

/// Records the transfer, or turns into one the movement that already existed. Returns its identifier.
pub(super) fn move_money(
    c: &Connection,
    money: &LoanMoney,
    m: &Movement,
    now: i64,
) -> ApiResult<String> {
    let link = |id: &str, was: Option<(&str, Option<&str>)>| {
        c.execute(
            "INSERT INTO loan_movements (transaction_id, loan_id, was, category_id)
             VALUES (?1, ?2, ?3, ?4)",
            params![id, m.loan, was.map(|w| w.0), was.and_then(|w| w.1)],
        )
    };
    match money {
        LoanMoney::New { transaction_id, account_id, charges_gmf, repeated } => {
            let id = check_id(transaction_id)?;
            if accounts::for_rules(&Sqlite(c), account_id)?.currency != m.currency {
                return Err(invalid(ErrorCode::LoanCurrency));
            }
            let seen = if m.comes_in { m.amount } else { -m.amount };
            if let (false, Some(date)) = (*repeated, already(c, account_id, seen, m.date)?) {
                return Err(ApiError::Conflict(ErrorCode::LoanMoneyRecorded { date }));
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
            transactions::record(&Sqlite(c), &input, now)?;
            link(&id, None)?;
            Ok(id)
        }
        LoanMoney::Existing { transaction_id: id } => {
            let x = existing(c, id, m.comes_in)?;
            if x.currency != m.currency.code() {
                return Err(invalid(ErrorCode::LoanCurrency));
            }
            // The first entry of a transfer is where the money leaves from.
            c.execute("DELETE FROM entries WHERE id = ?1", [x.entry])?;
            let own = (x.account.as_str(), if m.comes_in { x.amount } else { -x.amount });
            let other = (m.loan, -own.1);
            for (account, amount) in if m.comes_in { [other, own] } else { [own, other] } {
                c.execute(
                    "INSERT INTO entries (transaction_id, account_id, amount, role)
                     VALUES (?1, ?2, ?3, 'main')",
                    params![id, account, amount],
                )?;
            }
            become_kind(c, id, "transfer", now)?;
            link(id, Some((&x.was, x.category.as_deref())))?;
            Ok(id.clone())
        }
    }
}

fn become_kind(c: &Connection, id: &str, kind: &str, now: i64) -> ApiResult<()> {
    c.execute(
        "UPDATE transactions SET kind = ?2, version = version + 1, updated_at = ?3 WHERE id = ?1",
        params![id, kind, now],
    )?;
    Ok(())
}

/// Gives a movement that already existed back what it was. Returns whether it was one.
pub(super) fn detach(c: &Connection, loan: &str, id: &str, now: i64) -> ApiResult<bool> {
    let was: Option<(Option<String>, Option<String>)> = c
        .prepare_cached("SELECT was, category_id FROM loan_movements WHERE transaction_id = ?1")?
        .query_row([id], |f| Ok((f.get(0)?, f.get(1)?)))
        .optional()?;
    let Some((Some(kind), category)) = was else { return Ok(false) };
    c.execute("DELETE FROM entries WHERE transaction_id = ?1 AND account_id = ?2", [id, loan])?;
    c.execute(
        "UPDATE entries SET category_id = ?2 WHERE transaction_id = ?1 AND role = 'main'",
        params![id, category],
    )?;
    become_kind(c, id, &kind, now)?;
    // Its interest goes with it.
    c.execute("DELETE FROM loan_movements WHERE transaction_id = ?1", [id])?;
    Ok(true)
}

/// The live transfer that lowered what is owed.
fn payment(loan: &Loan, id: &str) -> ApiResult<Date> {
    let found = loan.movements.iter().find(|m| m.transaction_id == id);
    found
        .filter(|m| m.kind == LoanMovementKind::Payment)
        .map(|m| m.date)
        .ok_or(ApiError::NotFound(ErrorCode::TransactionNotFound))
}

fn check_interest(interest: i64) -> ApiResult<()> {
    if (0..=MAX_AMOUNT).contains(&interest) {
        Ok(())
    } else {
        Err(invalid(ErrorCode::AmountNotPositive))
    }
}

/// The interest is charged to the loan itself: the payment covers it and the rest lowers the debt.
fn charge(
    c: &Connection,
    loan: &Loan,
    payment: &str,
    date: Date,
    d: &LoanInterestInput,
    now: i64,
) -> ApiResult<()> {
    check_interest(d.interest)?;
    let previous: Option<String> = c
        .prepare_cached("SELECT interest_id FROM loan_movements WHERE transaction_id = ?1")?
        .query_row([payment], |f| f.get(0))
        .optional()?
        .flatten();
    if let Some(previous) = previous {
        c.execute("DELETE FROM transactions WHERE id = ?1", [previous])?;
    }
    if d.interest == 0 {
        return Ok(());
    }
    let id = check_id(&d.interest_id)?;
    let (kind, category) = match loan.direction {
        LoanDirection::Borrowed => (TransactionKind::Expense, "intereses"),
        LoanDirection::Lent => (TransactionKind::Income, "rendimientos"),
    };
    // The user may have deleted or archived it: then it goes without one.
    let usable = c
        .prepare_cached("SELECT 1 FROM categories WHERE id = ?1 AND archived = 0")?
        .exists([category])?;
    let input = TransactionInput {
        category_id: usable.then(|| category.to_owned()),
        description: format!("Intereses: {}", loan.name),
        ..TransactionInput::new(id.clone(), date, kind, loan.id.clone(), d.interest)
    };
    transactions::record(&Sqlite(c), &input, now)?;
    c.execute(
        "INSERT INTO loan_movements (transaction_id, loan_id, interest_id) VALUES (?1, ?2, ?3)
         ON CONFLICT (transaction_id) DO UPDATE SET interest_id = excluded.interest_id",
        params![payment, loan.id, id],
    )?;
    Ok(())
}

pub async fn pay(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<LoanPaymentInput>,
) -> ApiResult<Json<Loan>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let loan = one(c, &id, today)?;
        let tx = match &d.money {
            LoanMoney::New { transaction_id, .. } => check_id(transaction_id)?,
            LoanMoney::Existing { transaction_id } => transaction_id.clone(),
        };
        let lent = |m: &&LoanMovement| m.kind == LoanMovementKind::Disbursement;
        if loan.movements.iter().filter(lent).any(|m| m.transaction_id == tx) {
            return Err(invalid(ErrorCode::TransactionDoesNotMatch));
        }
        // Already recorded: the answer got lost, or it came from two devices.
        let done = c
            .prepare_cached(
                "SELECT 1 FROM loan_movements WHERE transaction_id = ?1 AND loan_id = ?2",
            )?
            .exists([&tx, &id])?;
        if done {
            return Ok(Json(loan));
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
            loan: &id,
            currency: loan.currency,
            comes_in,
            amount,
            date,
            description: format!("Abono: {}", loan.name),
        };
        move_money(c, &d.money, &m, now)?;
        let interest = LoanInterestInput { interest: d.interest, interest_id: d.interest_id };
        charge(c, &loan, &tx, date, &interest, now)?;
        Ok(Json(one(c, &id, today)?))
    })
    .await
}

/// Says how much of a payment was interest. Also for one recorded from the schedules.
pub async fn set_interest(
    e: AppState,
    Path((id, tx)): Path<(String, String)>,
    JsonBody(d): JsonBody<LoanInterestInput>,
) -> ApiResult<Json<Loan>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let loan = one(c, &id, today)?;
        charge(c, &loan, &tx, payment(&loan, &tx)?, &d, now)?;
        Ok(Json(one(c, &id, today)?))
    })
    .await
}

/// Undoes a payment with its interest. A movement that already existed goes back to what it was.
pub async fn forget(e: AppState, Path((id, tx)): Path<(String, String)>) -> ApiResult<Json<Loan>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let loan = one(c, &id, today)?;
        payment(&loan, &tx)?;
        if !detach(c, &id, &tx, now)? {
            c.execute(
                "UPDATE transactions SET deleted_at = ?2, updated_at = ?2, version = version + 1
                 WHERE id = ?1 AND deleted_at IS NULL",
                params![tx, now],
            )?;
        }
        Ok(Json(one(c, &id, today)?))
    })
    .await
}
