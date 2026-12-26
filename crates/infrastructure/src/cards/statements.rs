//! Real statements: imported with their rows or typed by hand.

use super::ledger::Ledger;
use super::{CardInput, CardView, card_account, invalid, save, settings, view};
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::import::Record;
use crate::import::reading::RowKeys;
use crate::sqlite::Sqlite;
use crate::web::JsonBody;
use axum::{Json, extract::Path};
use jiff::{ToSpan, civil::Date};
use keel_application::cards::CardDetail;
use keel_application::categories;
use keel_application::input::check_date;
use keel_application::transactions::{self, TransactionInput};
use keel_domain::cards::{
    CardNature, CardRates, CardTerms, ExcessPolicy, InterestMethod, PaymentRule,
};
use keel_domain::money::MAX_AMOUNT;
use keel_domain::money::rate::Rate;
use keel_domain::statements::{CardLine, CardStatement, Product};
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, OptionalExtension, params};
use serde::Deserialize;
use std::collections::HashSet;
use ts_rs::TS;
use uuid::Uuid;

/// What a statement says, typed by hand.
#[derive(Debug, Deserialize, TS)]
#[ts(export)]
pub struct StatementInput {
    #[ts(type = "string")]
    pub due: Date,
    pub minimum: i64,
    /// Negative if the balance is in favor.
    pub total: i64,
    pub interest: i64,
    pub late_interest: i64,
}

pub async fn put(
    e: AppState,
    Path((id, cutoff)): Path<(String, Date)>,
    JsonBody(d): JsonBody<StatementInput>,
) -> ApiResult<Json<CardView>> {
    let today = e.clock.today();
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
    e.db.write(move |c| {
        card_account(c, &id, today)?;
        settings(c, &id)?.ok_or(invalid(ErrorCode::CardNotConfigured))?;
        if is_imported(c, &id, cutoff)? == Some(true) {
            return Err(ApiError::Conflict(ErrorCode::StatementImported));
        }
        c.execute(
            "INSERT INTO card_statements (account_id, cutoff, due, minimum, total, interest, late_interest)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
             ON CONFLICT DO UPDATE SET due = excluded.due, minimum = excluded.minimum,
               total = excluded.total, interest = excluded.interest,
               late_interest = excluded.late_interest",
            params![
                id,
                cutoff.to_string(),
                d.due.to_string(),
                d.minimum,
                d.total,
                d.interest,
                d.late_interest
            ],
        )?;
        Ok(Json(view(c, &id, today)?))
    })
    .await
}

/// `None` if there is no statement on that date.
fn is_imported(c: &Connection, id: &str, cutoff: Date) -> ApiResult<Option<bool>> {
    Ok(c.prepare_cached(
        "SELECT import_id IS NOT NULL FROM card_statements WHERE account_id = ?1 AND cutoff = ?2",
    )?
    .query_row([id, &cutoff.to_string()], |f| f.get(0))
    .optional()?)
}

/// Removes a statement typed by hand. Imported ones leave with their import.
pub async fn delete(
    e: AppState,
    Path((id, cutoff)): Path<(String, Date)>,
) -> ApiResult<Json<CardView>> {
    let today = e.clock.today();
    e.db.write(move |c| {
        match is_imported(c, &id, cutoff)? {
            None => return Err(ApiError::NotFound(ErrorCode::StatementNotFound)),
            Some(true) => return Err(ApiError::Conflict(ErrorCode::StatementImported)),
            Some(false) => {}
        }
        c.execute(
            "DELETE FROM card_statements WHERE account_id = ?1 AND cutoff = ?2",
            [&id, &cutoff.to_string()],
        )?;
        Ok(Json(view(c, &id, today)?))
    })
    .await
}

/// Records as expenses the interest and fees of a cutoff that have no transaction yet.
/// Repeating it does nothing: once recorded they are no longer missing.
pub async fn record_costs(
    e: AppState,
    Path((id, cutoff)): Path<(String, Date)>,
) -> ApiResult<Json<CardView>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    e.db.write(move |c| {
        card_account(c, &id, today)?;
        let s = settings(c, &id)?.ok_or(invalid(ErrorCode::CardNotConfigured))?;
        let run = Ledger::load(c, &id, &s)?.run(today);
        let closed = run
            .closed
            .iter()
            .find(|x| x.cutoff() == cutoff)
            .ok_or(ApiError::NotFound(ErrorCode::StatementNotFound))?;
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
                description: description.into(),
                category_id: category_for(c, nature)?,
                card: Some(plain(nature)),
                ..TransactionInput::new(
                    new_id,
                    cutoff,
                    TransactionKind::Expense,
                    id.clone(),
                    amount,
                )
            };
            transactions::record(&Sqlite(c), &input, now)?;
        }
        Ok(Json(view(c, &id, today)?))
    })
    .await
}

fn plain(nature: CardNature) -> CardDetail {
    CardDetail { nature, installments: 1, with_interest: false, annual_rate: None, target_id: None }
}

/// The initial categories for interest and fees, if they are still in use.
pub fn category_for(c: &Connection, nature: CardNature) -> ApiResult<Option<String>> {
    let id = match nature {
        CardNature::Interest | CardNature::LateInterest => "intereses",
        CardNature::Fee => "comisiones",
        _ => return Ok(None),
    };
    let usable = categories::validate(&Sqlite(c), id, TransactionKind::Expense);
    Ok(usable.is_ok().then(|| id.to_owned()))
}

/// Saves the statements that came with an import, already registered row by row.
pub fn save_imported(
    r: &Record,
    account_id: &str,
    product: Product,
    statements: &[&CardStatement],
) -> ApiResult<()> {
    let is_card =
        r.c.prepare_cached("SELECT 1 FROM accounts WHERE id = ?1 AND role = 'card'")?
            .exists([account_id])?;
    let Some(last) = statements.last().filter(|_| is_card) else { return Ok(()) };
    if settings(r.c, account_id)?.is_none() {
        let input = CardInput {
            version: 0,
            credit_limit: last.credit_limit.unwrap_or_default(),
            last4: last.last4.clone().unwrap_or_default(),
            terms: usual_terms(product, statements),
            rates: CardRates::default(),
        };
        save(r.c, account_id, &input, Some(&r.id))?;
    }
    let mut keys = RowKeys::default();
    for s in statements {
        let cutoff = s.to.to_string();
        let exists = is_imported(r.c, account_id, s.to)? == Some(true);
        if !exists {
            r.c.execute(
                "INSERT OR REPLACE INTO card_statements (account_id, cutoff, from_date, due,
                   minimum, total, alternative, interest, late_interest, import_id)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)",
                params![
                    account_id,
                    cutoff,
                    s.from.to_string(),
                    s.due.to_string(),
                    s.minimum,
                    s.total,
                    s.alternative,
                    s.interest,
                    s.late_interest,
                    r.id
                ],
            )?;
        }
        let mut used: HashSet<String> = HashSet::new();
        for (i, line) in (0_i64..).zip(&s.lines) {
            let known = if line.is_new {
                r.find("reading", "transaction", &keys.of(account_id, &line.row))?
            } else {
                earlier_purchase(r.c, account_id, line, &used)?
            };
            // It may have been deleted since.
            let transaction = match known {
                Some(id) if exists_transaction(r.c, &id)? => Some(id),
                _ => None,
            };
            if let Some(id) = &transaction {
                used.insert(id.clone());
                remember_detail(r, id, line)?;
            }
            if !exists {
                let text =
                    serde_json::to_string(line).map_err(|e| ApiError::Internal(e.to_string()))?;
                r.c.prepare_cached(
                    "INSERT INTO card_lines (account_id, cutoff, position, transaction_id, line)
                     VALUES (?1, ?2, ?3, ?4, ?5)",
                )?
                .execute(params![account_id, cutoff, i, transaction, text])?;
            }
        }
    }
    Ok(())
}

fn exists_transaction(c: &Connection, id: &str) -> ApiResult<bool> {
    Ok(c.prepare_cached("SELECT 1 FROM transactions WHERE id = ?1")?.exists([id])?)
}

/// The transaction of a purchase that is still being paid: the one an earlier statement gave it
/// or, failing that, one with its amount and about its date.
fn earlier_purchase(
    c: &Connection,
    account_id: &str,
    l: &CardLine,
    used: &HashSet<String>,
) -> ApiResult<Option<String>> {
    let error = |_| invalid(ErrorCode::InvalidDate);
    let from = l.row.date.checked_sub(3.days()).map_err(error)?;
    let to = l.row.date.checked_add(3.days()).map_err(error)?;
    let mut s = c.prepare_cached(
        "SELECT m.id FROM transactions m
         JOIN entries p ON p.transaction_id = m.id AND p.account_id = ?1
         LEFT JOIN card_lines x ON x.transaction_id = m.id AND x.account_id = ?1
         WHERE m.deleted_at IS NULL AND coalesce(p.date, m.date) BETWEEN ?2 AND ?3
         GROUP BY m.id HAVING sum(p.amount) = ?4
         ORDER BY abs(julianday(m.date) - julianday(?5)), count(x.position) = 0, m.id",
    )?;
    let ids: Vec<String> = s
        .query_map(
            params![
                account_id,
                from.to_string(),
                to.to_string(),
                l.row.amount,
                l.row.date.to_string()
            ],
            |f| f.get(0),
        )?
        .collect::<Result<_, _>>()?;
    Ok(ids.into_iter().find(|id| !used.contains(id)))
}

/// Completes the transaction with what the statement says. What the user wrote is kept.
fn remember_detail(r: &Record, id: &str, l: &CardLine) -> ApiResult<()> {
    let known =
        r.c.prepare_cached("SELECT 1 FROM card_details WHERE transaction_id = ?1")?.exists([id])?;
    let Some(nature) = l.row.nature.filter(|_| !known) else { return Ok(()) };
    let rate = l.monthly_rate.filter(|r| !r.is_zero()).map(Rate::from_monthly);
    let is_debt = matches!(nature, CardNature::Purchase | CardNature::Advance);
    // Once paid, the statement stops saying in how many installments it was bought.
    let with_interest = rate.is_some() && (l.installments > 1 || nature == CardNature::Advance);
    let detail = CardDetail {
        installments: if is_debt { l.installments.clamp(1, 120) } else { 1 },
        with_interest: is_debt && with_interest,
        annual_rate: rate.filter(|_| is_debt && with_interest),
        ..plain(nature)
    };
    Ok(Sqlite(r.c).write_detail(id, &detail, Some(&r.id))?)
}

/// How each known bank calculates, checked against its statements.
fn usual_terms(product: Product, statements: &[&CardStatement]) -> CardTerms {
    let cutoff_day = statements.iter().map(|s| s.to.day()).max().unwrap_or(30);
    // The due date moves on holidays, always forward.
    let due_day = statements.iter().map(|s| s.due.day()).min().unwrap_or(10);
    let base = CardTerms {
        interest_method: InterestMethod::Daily,
        ..CardTerms::new(cutoff_day, PaymentRule::DayOfMonth(due_day))
    };
    match product {
        // Its statement is dated the day after the period ends.
        Product::NuCard => CardTerms {
            cutoff_day: cutoff_day % 31 + 1,
            includes_cutoff_day: false,
            defers_first_interest: true,
            ..base
        },
        Product::RappiCard => CardTerms {
            excess: ExcessPolicy::OldestPurchase,
            truncates_installments: true,
            charges_payment_day: true,
            alternative_percent: Some(30),
            ..base
        },
        _ => base,
    }
}

/// Removes what an import left in the cards.
pub fn revert_import(c: &Connection, import_id: &str) -> ApiResult<()> {
    for table in ["card_statements", "card_details", "cards"] {
        c.execute(&format!("DELETE FROM {table} WHERE import_id = ?1"), [import_id])?;
    }
    Ok(())
}
