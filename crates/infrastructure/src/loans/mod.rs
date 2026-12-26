//! Loans given and received. Each one is an account whose balance is what is owed, so it counts in
//! the net worth like the others. Lending, borrowing and paying are transfers; only the interest is
//! an expense or income.

pub mod payments;

use crate::AppState;
use crate::accounts::{self, Account, AccountKind, NewAccount};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::prices::stored_date;
use crate::web::JsonBody;
use axum::{
    Json,
    extract::{Path, Query},
};
use jiff::{ToSpan, civil::Date};
use keel_application::input::{check_date, check_id, check_name};
use keel_domain::loans::{LoanDirection, installments_left, interest};
use keel_domain::money::rate::Rate;
use keel_domain::money::{Currency, MAX_AMOUNT, divide_rounding, sum};
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// Which movement of the bank it is.
#[derive(Debug, Deserialize, TS)]
#[serde(tag = "source", rename_all = "lowercase")]
#[ts(export)]
pub enum LoanMoney {
    New {
        /// Created by the device. Repeating the request does not move the money twice.
        transaction_id: String,
        account_id: String,
        charges_gmf: bool,
        /// There is another one alike and it is not the same.
        #[serde(default)]
        repeated: bool,
    },
    /// An expense or income that is already recorded: it becomes a transfer with the loan.
    Existing { transaction_id: String },
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct NewLoan {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub name: String,
    pub direction: LoanDirection,
    pub currency: Currency,
    /// What is owed on that date. With an existing movement, they are those of the movement.
    pub amount: i64,
    #[ts(type = "string")]
    pub date: Date,
    pub annual: Option<Rate>,
    #[ts(type = "string | null")]
    pub due: Option<Date>,
    /// What is paid each month, with its interest.
    #[serde(default)]
    pub installment: Option<i64>,
    /// Empty if the money moved before what Keel knows.
    pub money: Option<LoanMoney>,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct LoanEdit {
    pub version: i64,
    pub name: String,
    pub annual: Option<Rate>,
    #[ts(type = "string | null")]
    pub due: Option<Date>,
    /// Zero removes it. Without it, it stays as it was.
    #[serde(default)]
    pub installment: Option<i64>,
    pub archived: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum LoanMovementKind {
    /// The money that was lent.
    Disbursement,
    Payment,
    /// Interest or charges on their own.
    Interest,
    Adjustment,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct LoanMovement {
    pub transaction_id: String,
    #[ts(type = "string")]
    pub date: Date,
    pub kind: LoanMovementKind,
    /// Positive, except for an adjustment that lowers what is owed.
    pub amount: i64,
    /// The part of a payment that is interest.
    pub interest: i64,
    /// Where the money went to or came from.
    pub account_id: Option<String>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Loan {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub direction: LoanDirection,
    pub currency: Currency,
    pub archived: bool,
    pub annual: Option<Rate>,
    #[ts(type = "string | null")]
    pub due: Option<Date>,
    /// What is left. Negative if more was paid.
    pub owed: i64,
    /// Payments without their interest.
    pub repaid: i64,
    pub interest: i64,
    /// What the interest since the last payment would be. Only with a rate.
    pub suggested_interest: Option<i64>,
    /// What is paid each month: the one the user wrote or, without it, the usual payment.
    pub installment: Option<i64>,
    /// Nobody wrote it: it comes from the payments.
    pub installment_guessed: bool,
    /// Empty without an installment, or if it does not cover the interest.
    pub installments_left: Option<u32>,
    /// From the most recent to the oldest.
    pub movements: Vec<LoanMovement>,
    /// Only what was recorded when it was created: it can be deleted.
    pub untouched: bool,
}

fn invalid(code: ErrorCode) -> ApiError {
    ApiError::Invalid(code)
}

struct Terms {
    direction: LoanDirection,
    annual: Option<Rate>,
    due: Option<Date>,
    installment: Option<i64>,
}

fn terms(c: &Connection, id: &str) -> ApiResult<Terms> {
    let row = c
        .prepare_cached(
            "SELECT direction, annual, due, installment FROM loans WHERE account_id = ?1",
        )?
        .query_row([id], |f| {
            let text = |i| f.get::<_, Option<String>>(i);
            Ok((f.get::<_, String>(0)?, text(1)?, text(2)?, f.get(3)?))
        })
        .optional()?;
    let (direction, annual, due, installment) =
        row.ok_or(ApiError::NotFound(ErrorCode::LoanNotFound))?;
    Ok(Terms {
        direction: LoanDirection::from_code(&direction).ok_or(ApiError::Internal(direction))?,
        annual: annual.as_deref().and_then(Rate::parse),
        due: due.as_deref().map(stored_date).transpose()?,
        installment,
    })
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

pub fn all(c: &Connection, today: Date) -> ApiResult<Vec<Loan>> {
    let accounts = accounts::all(c, today)?.into_iter();
    accounts.filter(|a| a.kind == AccountKind::Loan).map(|a| view(c, a, today)).collect()
}

fn one(c: &Connection, id: &str, today: Date) -> ApiResult<Loan> {
    terms(c, id)?;
    view(c, accounts::find(c, id, today)?, today)
}

fn view(c: &Connection, a: Account, today: Date) -> ApiResult<Loan> {
    let t = terms(c, &a.id)?;
    let sign = t.direction.sign();
    let mut s = c.prepare_cached(
        "SELECT m.id, m.date, m.kind, sum(p.amount),
                (SELECT o.account_id FROM entries o
                 WHERE o.transaction_id = m.id AND o.account_id <> ?1 LIMIT 1),
                (SELECT abs(sum(x.amount)) FROM transactions i JOIN entries x ON x.transaction_id = i.id
                 WHERE i.id = v.interest_id AND i.deleted_at IS NULL),
                EXISTS (SELECT 1 FROM loan_movements y WHERE y.interest_id = m.id)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id AND p.account_id = ?1
         LEFT JOIN loan_movements v ON v.transaction_id = m.id
         WHERE m.deleted_at IS NULL GROUP BY m.id ORDER BY m.date DESC, m.created_at DESC, m.id DESC",
    )?;
    let mut rows = s.query([&a.id])?;
    let mut movements = vec![];
    let (mut paid, mut total_interest) = (0_i64, 0_i64);
    while let Some(f) = rows.next()? {
        let kind: String = f.get(2)?;
        // Positive if it raises what is owed.
        let raises = sign * f.get::<_, i64>(3)?;
        let interest = f.get::<_, Option<i64>>(5)?.unwrap_or(0);
        let kind = match TransactionKind::from_code(&kind) {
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
        if f.get::<_, bool>(6)? {
            continue;
        }
        movements.push(LoanMovement {
            transaction_id: f.get(0)?,
            date: stored_date(&f.get::<_, String>(1)?)?,
            amount: if kind == LoanMovementKind::Adjustment { raises } else { raises.abs() },
            kind,
            interest,
            account_id: f.get(4)?,
        });
    }
    let owed = sign * a.balance;
    let since = movements.iter().find(|m| m.kind != LoanMovementKind::Adjustment).map(|m| m.date);
    let untouched = {
        let recorded = movements.iter().all(|m| m.kind == LoanMovementKind::Disbursement);
        recorded && movements.len() <= 1 && !is_scheduled(c, &a.id)?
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

fn is_scheduled(c: &Connection, id: &str) -> ApiResult<bool> {
    Ok(c.prepare_cached("SELECT 1 FROM schedules WHERE ?1 IN (account_id, to_account_id)")?
        .exists([id])?)
}

/// The direction of a loan, if the account is one.
pub fn direction_of(c: &Connection, account: &str) -> ApiResult<Option<LoanDirection>> {
    let code: Option<String> = c
        .prepare_cached("SELECT direction FROM loans WHERE account_id = ?1")?
        .query_row([account], |f| f.get(0))
        .optional()?;
    Ok(code.as_deref().and_then(LoanDirection::from_code))
}

pub async fn list(e: AppState) -> ApiResult<Json<Vec<Loan>>> {
    let today = e.clock.today();
    e.db.read(move |c| Ok(Json(all(c, today)?))).await
}

fn check_amount(amount: i64) -> ApiResult<()> {
    match amount {
        ..=0 => Err(invalid(ErrorCode::AmountNotPositive)),
        a if a > MAX_AMOUNT => Err(invalid(ErrorCode::AmountTooLarge)),
        _ => Ok(()),
    }
}

/// The installment that is saved: zero is none.
fn written(installment: Option<i64>) -> ApiResult<Option<i64>> {
    let some = installment.filter(|x| *x != 0);
    some.map(check_amount).transpose()?;
    Ok(some)
}

/// Loans are recorded once the money moved.
fn check_past(date: Date, today: Date) -> ApiResult<()> {
    check_date(date)?;
    if date > today { Err(invalid(ErrorCode::FutureDate)) } else { Ok(()) }
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewLoan>) -> ApiResult<Json<Loan>> {
    let id = check_id(&d.id)?;
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        if c.prepare_cached("SELECT 1 FROM accounts WHERE id = ?1")?.exists([&id])? {
            return Ok(Json(one(c, &id, today)?));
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
        c.execute(
            "INSERT INTO loans (account_id, direction, annual, due, installment)
             VALUES (?1, ?2, ?3, ?4, ?5)",
            params![
                id,
                d.direction.code(),
                d.annual.map(|r| r.to_string()),
                d.due.map(|x| x.to_string()),
                written(d.installment)?
            ],
        )?;
        if let Some(money) = &d.money {
            let m = payments::Movement {
                loan: &id,
                currency: d.currency,
                // What is borrowed comes in, and what is lent goes out.
                comes_in: d.direction == LoanDirection::Borrowed,
                amount,
                date,
                description: format!("Préstamo: {}", account.name.trim()),
            };
            payments::move_money(c, money, &m, now)?;
        }
        Ok(Json(one(c, &id, today)?))
    })
    .await
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<LoanEdit>,
) -> ApiResult<Json<Loan>> {
    let today = e.clock.today();
    e.db.write(move |c| {
        let loan = one(c, &id, today)?;
        if loan.version != d.version {
            return Err(ApiError::Conflict(ErrorCode::LoanChanged));
        }
        if d.archived && loan.owed != 0 {
            return Err(invalid(ErrorCode::LoanPending));
        }
        if let Some(due) = d.due {
            check_date(due)?;
        }
        let name = check_name(&d.name)?;
        accounts::save_unique(c.execute(
            "UPDATE accounts SET name = ?2, archived = ?3, version = version + 1 WHERE id = ?1",
            params![id, name, d.archived],
        ))?;
        c.execute(
            "UPDATE loans SET annual = ?2, due = ?3 WHERE account_id = ?1",
            params![id, d.annual.map(|r| r.to_string()), d.due.map(|x| x.to_string())],
        )?;
        if d.installment.is_some() {
            c.execute(
                "UPDATE loans SET installment = ?2 WHERE account_id = ?1",
                params![id, written(d.installment)?],
            )?;
        }
        Ok(Json(one(c, &id, today)?))
    })
    .await
}

#[derive(Deserialize)]
pub struct Version {
    version: i64,
}

/// Only for one created by mistake: with payments it is history, and it is archived instead.
/// The movement that already existed goes back to what it was.
pub async fn delete(
    e: AppState,
    Path(id): Path<String>,
    Query(v): Query<Version>,
) -> ApiResult<Json<()>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        let loan = one(c, &id, today)?;
        if loan.version != v.version {
            return Err(ApiError::Conflict(ErrorCode::LoanChanged));
        }
        if !loan.untouched {
            return Err(invalid(ErrorCode::LoanHasMovements));
        }
        // Also those that were deleted: importing them again must still recognize them.
        let existed: Vec<String> = c
            .prepare_cached(
                "SELECT transaction_id FROM loan_movements WHERE loan_id = ?1 AND was IS NOT NULL",
            )?
            .query_map([&id], |f| f.get(0))?
            .collect::<Result<_, _>>()?;
        for tx in existed {
            payments::detach(c, &id, &tx, now)?;
        }
        // Whatever is left of it here is its own: the opening, its transfer and what was deleted.
        c.execute(
            "DELETE FROM transactions WHERE id IN (SELECT transaction_id FROM entries WHERE account_id = ?1)",
            [&id],
        )?;
        c.execute("DELETE FROM accounts WHERE id = ?1", [&id])?;
        Ok(Json(()))
    })
    .await
}

/// The ones with a date to finish paying, for the calendar.
pub fn dues(c: &Connection, today: Date) -> ApiResult<Vec<Loan>> {
    let list = all(c, today)?.into_iter();
    Ok(list.filter(|l| !l.archived && l.due.is_some() && l.owed > 0).collect())
}

/// Whether a movement of the same account and amount is recorded within a few days.
fn already(c: &Connection, account: &str, amount: i64, date: Date) -> ApiResult<Option<String>> {
    let near = |days: i64| date.saturating_add(days.days()).to_string();
    Ok(c.prepare_cached(
        "SELECT min(m.date) FROM transactions m JOIN entries p ON p.transaction_id = m.id
         WHERE m.deleted_at IS NULL AND m.kind IN ('income','expense') AND p.account_id = ?1
           AND p.role = 'main' AND p.amount = ?2 AND coalesce(p.date, m.date) BETWEEN ?3 AND ?4",
    )?
    .query_row(params![account, amount, near(-5), near(5)], |f| f.get(0))?)
}
