use super::{Recording, Transaction, TransactionInput, TransactionWrites, find};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::fingerprint::fingerprint;
use crate::input::{check_date, check_id};
use crate::{accounts, cards, categories};
use keel_domain::money::{Currency, divide_rounding, sum};
use keel_domain::transactions::{Charge, EntryRole, Order, TransactionKind, compose};

/// Saves what a device sent. Repeating the request answers what was saved.
pub fn create(
    s: &(impl Recording + ?Sized),
    mut d: TransactionInput,
    now: i64,
) -> AppResult<Transaction> {
    d.id = check_id(&d.id)?;
    if d.kind == TransactionKind::Opening {
        return Err(AppError::Invalid(ErrorCode::OpeningNeedsAccount));
    }
    match s.fingerprint_of(&d.id)? {
        Some(prior) if prior != request_of(&d)? => {
            return Err(AppError::Conflict(ErrorCode::TransactionAlreadySaved));
        }
        Some(_) => {}
        None => record(s, &d, now)?,
    }
    find(s, &d.id)
}

/// Saves the transaction, its entries, what it means for a card and its tags.
pub fn record(s: &(impl Recording + ?Sized), d: &TransactionInput, now: i64) -> AppResult<()> {
    check_texts(d)?;
    s.add_transaction(d, &request_of(d)?, now)?;
    add_parts(s, d, None)
}

pub fn edit(
    s: &(impl Recording + ?Sized),
    d: &TransactionInput,
    version: i64,
    now: i64,
) -> AppResult<Transaction> {
    change(s, d, version, now)?;
    find(s, &d.id)
}

/// Rewrites a transaction, only if nobody changed it since that version.
pub fn change(
    s: &(impl Recording + ?Sized),
    d: &TransactionInput,
    version: i64,
    now: i64,
) -> AppResult<()> {
    check_texts(d)?;
    let current = find(s, &d.id)?;
    if current.version != version {
        return Err(AppError::Conflict(ErrorCode::TransactionChanged));
    }
    let is_opening = current.kind == TransactionKind::Opening;
    if is_opening != (d.kind == TransactionKind::Opening) || (is_opening && d.account_id != d.id) {
        return Err(AppError::Invalid(ErrorCode::OpeningCannotConvert));
    }
    let charged = charged(&current, d)?;
    s.rewrite_transaction(d, now)?;
    add_parts(s, d, charged)
}

/// What identifies a request, so that repeating it is told apart from changing it.
fn request_of(d: &TransactionInput) -> AppResult<String> {
    let text = serde_json::to_string(d).map_err(|e| AppError::Internal(e.to_string()))?;
    Ok(fingerprint(&text))
}

fn check_texts(d: &TransactionInput) -> AppResult<()> {
    check_date(d.date)?;
    if let Some(f) = d.to_date {
        check_date(f)?;
    }
    if d.description.chars().count() > 200 || d.note.chars().count() > 2000 {
        return Err(AppError::Invalid(ErrorCode::TextTooLong));
    }
    Ok(())
}

/// The tax a transaction already paid, for the amount it has now. Changing the tax in the settings
/// does not change what was recorded with the one before.
fn charged(current: &Transaction, d: &TransactionInput) -> AppResult<Option<Charged>> {
    let of = |role| {
        let own = current.entries.iter().filter(move |p| p.role == role);
        own.filter(|p| p.account_id == d.account_id).map(|p| -p.amount)
    };
    let (amount, tax) = (sum(of(EntryRole::Main))?, sum(of(EntryRole::Gmf))?);
    if !d.charges_gmf || tax <= 0 || amount <= 0 {
        return Ok(None);
    }
    let scaled = divide_rounding(i128::from(tax) * i128::from(d.amount), i128::from(amount));
    let tax = i64::try_from(scaled).map_err(|_| AppError::Invalid(ErrorCode::AmountTooLarge))?;
    Ok(Some(Charged { tax, same: amount == d.amount }))
}

struct Charged {
    tax: i64,
    /// Whether the amount did not change.
    same: bool,
}

fn charge(
    s: &(impl Recording + ?Sized),
    d: &TransactionInput,
    currency: Currency,
    before: Option<Charged>,
) -> AppResult<Charge> {
    let now = if d.charges_gmf { s.region()?.tax_on(currency) } else { None };
    Ok(match (before, now) {
        (Some(before), now) if before.same || now.is_none() => {
            Charge::Known(currency.round(before.tax))
        }
        (_, Some(percent)) => Charge::Percent(percent),
        _ => Charge::None,
    })
}

fn add_parts(
    s: &(impl Recording + ?Sized),
    d: &TransactionInput,
    before: Option<Charged>,
) -> AppResult<()> {
    add_entries(s, d, before)?;
    cards::save_detail(s, d)?;
    add_tags(s, &d.id, &d.tags)
}

fn add_entries(
    s: &(impl Recording + ?Sized),
    d: &TransactionInput,
    before: Option<Charged>,
) -> AppResult<()> {
    for category in d.splits.iter().filter_map(|p| p.category_id.as_ref()).chain(&d.category_id) {
        categories::validate(s, category, d.kind)?;
    }
    let target = d.to_account_id.as_deref();
    let source = accounts::for_rules(s, &d.account_id)?;
    let order = Order {
        kind: d.kind,
        amount: d.amount,
        category_id: d.category_id.clone(),
        splits: d.splits.clone(),
        charge: charge(s, d, source.currency, before)?,
        source,
        target: target.map(|id| accounts::for_rules(s, id)).transpose()?,
        to_amount: d.to_amount,
    };
    for mut p in compose(&order)? {
        if p.role == EntryRole::Gmf {
            p.category_id = Some(categories::GMF.to_owned());
        }
        let arrives = d.to_date.filter(|f| *f != d.date);
        s.add_entry(&d.id, &p, arrives.filter(|_| target == Some(p.account_id.as_str())))?;
    }
    Ok(())
}

pub(super) fn add_tags(
    s: &(impl TransactionWrites + ?Sized),
    id: &str,
    tags: &[String],
) -> AppResult<()> {
    if tags.len() > 20 {
        return Err(AppError::Invalid(ErrorCode::TooManyTags));
    }
    for name in tags.iter().map(|e| e.trim()).filter(|e| !e.is_empty()) {
        if name.chars().count() > 40 {
            return Err(AppError::Invalid(ErrorCode::TagTooLong));
        }
        s.add_tag(id, name)?;
    }
    Ok(())
}
