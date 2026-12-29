//! Real statements: imported with their rows or typed by hand.
use super::{
    CardDetail, CardInput, CardView,
    portfolio::{card_account, invalid, ledger, save, view},
};
use crate::categories;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_date;
use crate::transactions::{self, TransactionInput};
use crate::{Reading, Writing, import::RowKeys};
use jiff::{ToSpan, civil::Date};
use keel_domain::banks::CardStyle;
use keel_domain::cards::{CardNature, CardRates, CardTerms};
use keel_domain::money::MAX_AMOUNT;
use keel_domain::money::rate::Rate;
use keel_domain::statements::{CardLine, CardStatement};
use keel_domain::transactions::TransactionKind;
use serde::Deserialize;
use std::collections::HashSet;
use ts_rs::TS;
use uuid::Uuid;

/// What a statement says, typed by hand.
#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct StatementInput {
    #[ts(type = "string")]
    pub due: Date,
    pub minimum: i64,
    /// Negative if the balance is in favor.
    pub total: i64,
    pub interest: i64,
    pub late_interest: i64,
}

pub fn put(
    c: &dyn Writing,
    id: &str,
    cutoff: Date,
    d: StatementInput,
    today: Date,
) -> AppResult<CardView> {
    if cutoff > today {
        return Err(invalid(ErrorCode::FutureStatement));
    }
    check_date(cutoff)?;
    check_date(d.due)?;
    let in_range = |v: i64| (0..=MAX_AMOUNT).contains(&v);
    let adds_up = d.total >= d.minimum || d.minimum == 0;
    if !in_range(d.minimum) || !in_range(d.interest) || !in_range(d.late_interest) {
        return Err(invalid(ErrorCode::InvalidStatement));
    }
    if d.due <= cutoff || !adds_up || d.total.unsigned_abs() > MAX_AMOUNT.unsigned_abs() {
        return Err(invalid(ErrorCode::InvalidStatement));
    }
    card_account(c, id, today)?;
    c.card_settings(id)?.ok_or(invalid(ErrorCode::CardNotConfigured))?;
    if c.statement_imported(id, cutoff)? == Some(true) {
        return Err(AppError::Conflict(ErrorCode::StatementImported));
    }
    c.save_statement(id, cutoff, &d)?;
    view(c, id, today)
}
/// Removes a statement typed by hand. Imported ones leave with their import.
pub fn delete(c: &dyn Writing, id: &str, cutoff: Date, today: Date) -> AppResult<CardView> {
    match c.statement_imported(id, cutoff)? {
        None => return Err(AppError::NotFound(ErrorCode::StatementNotFound)),
        Some(true) => return Err(AppError::Conflict(ErrorCode::StatementImported)),
        Some(false) => {}
    }
    c.remove_statement(id, cutoff)?;
    view(c, id, today)
}
/// Records as expenses the interest and fees of a cutoff that have no transaction yet.
/// Repeating it does nothing: once recorded they are no longer missing.
pub fn record_costs(
    c: &dyn Writing,
    id: &str,
    cutoff: Date,
    today: Date,
    now: i64,
) -> AppResult<CardView> {
    card_account(c, id, today)?;
    let s = c.card_settings(id)?.ok_or(invalid(ErrorCode::CardNotConfigured))?;
    let run = ledger(c, id, &s)?.run(today);
    let closed = run
        .closed
        .iter()
        .find(|x| x.cutoff() == cutoff)
        .ok_or(AppError::NotFound(ErrorCode::StatementNotFound))?;
    let language = c.language()?;
    let kinds = [
        (CardNature::Interest, "Intereses corrientes"),
        (CardNature::LateInterest, "Intereses de mora"),
        (CardNature::Fee, "Cuota de manejo"),
    ];
    for ((nature, description), amount) in kinds.into_iter().zip(closed.unrecorded) {
        if amount == 0 {
            continue;
        }
        let new_id = Uuid::now_v7().to_string();
        let input = TransactionInput {
            description: language.say(description).into(),
            category_id: category_for(c, nature)?,
            card: Some(plain(nature)),
            ..TransactionInput::new(new_id, cutoff, TransactionKind::Expense, id.to_owned(), amount)
        };
        transactions::record(c, &input, now)?;
    }
    view(c, id, today)
}

fn plain(nature: CardNature) -> CardDetail {
    CardDetail { nature, installments: 1, with_interest: false, annual_rate: None, target_id: None }
}

/// The initial categories for interest and fees, if they are still in use.
pub fn category_for(c: &dyn Reading, nature: CardNature) -> AppResult<Option<String>> {
    let id = match nature {
        CardNature::Interest | CardNature::LateInterest => "intereses",
        CardNature::Fee => "comisiones",
        _ => return Ok(None),
    };
    let usable = categories::validate(c, id, TransactionKind::Expense);
    Ok(usable.is_ok().then(|| id.to_owned()))
}

mod imported;
pub use imported::*;
