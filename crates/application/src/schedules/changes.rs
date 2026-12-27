use super::*;
/// Checks the data and returns the currency of the schedule.
fn validate(c: &dyn Writing, d: &ScheduleData) -> AppResult<Currency> {
    let name = d.name.trim();
    if name.is_empty() || name.chars().count() > 60 {
        return Err(invalid(ErrorCode::NameLength));
    }
    if !d.recurrence.is_valid() {
        return Err(invalid(ErrorCode::InvalidRecurrence));
    }
    check_date(d.recurrence.start)?;
    let source = accounts::for_rules(c, &d.account_id)?;
    match (d.kind, &d.to_account_id) {
        (TransactionKind::Transfer, Some(target)) => {
            if *target == d.account_id {
                return Err(invalid(ErrorCode::SameAccount));
            }
            if accounts::for_rules(c, target)?.currency != source.currency {
                return Err(invalid(ErrorCode::ScheduleCurrency));
            }
            // What a card charges is already known, and changes every month.
            let card = c.transfer_involves_card(&d.account_id, target)?;
            if card {
                return Err(invalid(ErrorCode::CardPaymentScheduled));
            }
        }
        (TransactionKind::Transfer, None) => return Err(invalid(ErrorCode::MissingTarget)),
        (TransactionKind::Income | TransactionKind::Expense, None) => {}
        _ => return Err(invalid(ErrorCode::InvalidData)),
    }
    if let Some(category) = &d.category_id {
        categories::validate(c, category, d.kind)?;
    }
    Ok(source.currency)
}

pub(super) fn check_amount(amount: i64) -> AppResult<()> {
    match amount {
        ..=0 => Err(invalid(ErrorCode::AmountNotPositive)),
        a if a > MAX_AMOUNT => Err(invalid(ErrorCode::AmountTooLarge)),
        _ => Ok(()),
    }
}

pub fn create(c: &dyn Writing, mut d: NewSchedule, today: Date, now: i64) -> AppResult<String> {
    d.id = check_id(&d.id)?;
    if c.has_schedule(&d.id)? {
        return Ok(d.id);
    }
    let r = &d.data.recurrence;
    validate(c, &d.data)?;
    check_amount(d.amount)?;
    if r.start < today {
        return Err(invalid(ErrorCode::ScheduleStart));
    }
    c.insert_schedule(&d, today, now)?;
    Ok(d.id)
}
/// Changes what comes next. What was already recorded is not touched.
pub fn edit(
    c: &dyn Writing,
    id: &str,
    version: i64,
    d: ScheduleData,
    today: Date,
) -> AppResult<()> {
    let s = unchanged(c, id, version)?;
    if validate(c, &d)? != s.currency {
        return Err(invalid(ErrorCode::ScheduleCurrency));
    }
    if d.kind != s.kind {
        return Err(invalid(ErrorCode::InvalidData));
    }
    if !d.recurrence.same_dates(&s.recurrence) {
        // A new start never goes back over what is resolved, nor invents overdue dates.
        let earliest = s.agenda().open().next().map_or(today, |first| first.min(today));
        let start = d.recurrence.start;
        if start < earliest || s.last_resolved().is_some_and(|last| start <= last) {
            return Err(invalid(ErrorCode::ScheduleStart));
        }
    }
    // Turning it on does not record what was already waiting for an answer.
    let automatic_from = d.automatic.then(|| s.automatic_from.unwrap_or(today).to_string());
    c.edit_schedule(id, &d, automatic_from)
}

pub fn change_price(c: &dyn Writing, id: &str, d: PriceInput) -> AppResult<()> {
    let s = unchanged(c, id, d.version)?;
    check_amount(d.amount)?;
    check_date(d.from)?;
    if s.last_resolved().is_some_and(|last| d.from <= last) {
        return Err(invalid(ErrorCode::PriceDateTaken));
    }
    set_price(c, &s, d.from, d.amount)
}
/// From that date on. It replaces the changes that were planned for later.
pub(super) fn set_price(c: &dyn Writing, s: &Stored, from: Date, amount: i64) -> AppResult<()> {
    let before = s.prices.iter().rfind(|p| p.from < from).map(|p| p.amount);
    c.replace_schedule_price(&s.id, from, (before != Some(amount)).then_some(amount))
}

pub fn change_status(
    c: &dyn Writing,
    id: &str,
    d: StatusInput,
    today: Date,
    now: i64,
) -> AppResult<()> {
    let s = find(c, id)?;
    if s.status == d.status {
        return Ok(());
    }
    if s.version != d.version {
        return Err(AppError::Conflict(ErrorCode::ScheduleChanged));
    }
    let stopped_from = if d.status == ScheduleStatus::Active {
        // What fell in between stays as paused: it is never charged later.
        let from = s.stopped_from.unwrap_or(today);
        let whole = Agenda { stopped_from: None, ..s.agenda() };
        for date in whole.open().skip_while(|x| *x < from).take_while(|x| *x < today) {
            c.resolve_occurrence(&s.id, date, "paused", None, now)?;
        }
        None
    } else {
        Some(s.stopped_from.unwrap_or(today).to_string())
    };
    c.change_schedule_status(id, &d, stopped_from)
}
/// Only for one created by mistake: with something recorded it is cancelled instead.
pub fn delete(c: &dyn Writing, id: &str, version: i64) -> AppResult<()> {
    let s = unchanged(c, id, version)?;
    let used = c.has_schedule_history(&s.id)?;
    if used {
        return Err(invalid(ErrorCode::ScheduleHasHistory));
    }
    c.remove_schedule(&s.id)
}
