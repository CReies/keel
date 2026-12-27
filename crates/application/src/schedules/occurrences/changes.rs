use super::*;
/// Creates the transaction and resolves the date, both or neither.
fn record(
    c: &dyn Writing,
    s: &Stored,
    due: Date,
    date: Date,
    amount: i64,
    now: i64,
) -> AppResult<()> {
    let id = Uuid::now_v7().to_string();
    let d = TransactionInput {
        to_account_id: s.to_account_id.clone(),
        category_id: s.category_id.clone(),
        description: s.name.clone(),
        charges_gmf: s.charges_gmf,
        ..TransactionInput::new(id.clone(), date, s.kind, s.account_id.clone(), amount)
    };
    transactions::record(c, &d, now)?;
    c.resolve_occurrence(&s.id, due, "recorded", Some(&id), now)
}

/// Whether it falls on that date and it can be answered: it already arrived or it is the next one.
fn is_open(s: &Stored, date: Date, today: Date) -> bool {
    s.agenda().open().take_while(|d| *d <= date).any(|d| d == date)
        && (date <= today || s.agenda().next(today) == Some(date))
}

pub fn answer(
    c: &dyn Writing,
    id: &str,
    date: Date,
    r: &Resolution,
    today: Date,
    now: i64,
) -> AppResult<()> {
    let s = find(c, id)?;
    let prior = c.prior_occurrence(id, date)?;
    match (r, prior) {
        (_, None) if !is_open(&s, date, today) => {
            return Err(AppError::NotFound(ErrorCode::OccurrenceNotFound));
        }
        // Confirming twice, or from two devices, is the same as once.
        (Resolution::Record { .. }, Some((_, Some(_)))) => return Ok(()),
        (Resolution::Skip, Some((status, _))) if status == "skipped" => return Ok(()),
        (Resolution::Link { transaction_id, .. }, Some((_, Some(tx)))) if tx == *transaction_id => {
            return Ok(());
        }
        // The bank's transaction takes the place of the one recorded here.
        (Resolution::Link { .. }, Some((status, Some(tx)))) if status == "recorded" => {
            c.forget_occurrence(id, date, Some(&tx), now)?;
        }
        (_, Some(_)) => return Err(AppError::Conflict(ErrorCode::OccurrenceResolved)),
        (_, None) => {}
    }
    let (amount, update_price) = match r {
        Resolution::Record { date: day, amount, update_price } => {
            crate::schedules::check_amount(*amount)?;
            record(c, &s, date, *day, *amount, now)?;
            (*amount, *update_price)
        }
        Resolution::Link { transaction_id, update_price } => {
            (link(c, &s, date, transaction_id, now)?, *update_price)
        }
        Resolution::Skip => {
            c.resolve_occurrence(id, date, "skipped", None, now)?;
            return Ok(());
        }
    };
    if update_price {
        // Later dates already resolved keep their price.
        let s = find(c, id)?;
        let last = s.last_resolved().unwrap_or(date);
        let from =
            if last == date { Some(date) } else { s.agenda().open().find(|open| *open > last) };
        if let Some(from) = from {
            set_price(c, &s, from, amount)?;
        }
    }
    Ok(())
}

fn link(c: &dyn Writing, s: &Stored, date: Date, tx: &str, now: i64) -> AppResult<i64> {
    let taken = c.already_linked(tx)?;
    if taken {
        return Err(AppError::Conflict(ErrorCode::TransactionLinked));
    }
    let amount = c.linked_amount(s, tx)?;
    if amount == 0 {
        return Err(AppError::Invalid(ErrorCode::TransactionDoesNotMatch));
    }
    c.resolve_occurrence(&s.id, date, "linked", Some(tx), now)?;
    Ok(amount)
}
/// Undoes the answer given to a date.
pub fn reopen(c: &dyn Writing, id: &str, date: Date, today: Date, now: i64) -> AppResult<()> {
    let row = c.prior_occurrence(id, date)?;
    let Some((status, tx)) = row else { return Ok(()) };
    c.forget_occurrence(id, date, tx.as_deref().filter(|_| status == "recorded"), now)?;
    // It may no longer belong to its dates: then there is nothing to go back to.
    if is_open(&find(c, id)?, date, today) {
        Ok(())
    } else {
        Err(AppError::NotFound(ErrorCode::OccurrenceNotFound))
    }
}

pub fn due(c: &dyn Reading, today: Date) -> AppResult<Vec<(String, Date)>> {
    let list = c.schedules(None)?;
    Ok(list
        .iter()
        .flat_map(|s| {
            let from = s.automatic_from;
            let dates = from.map(|_| s.agenda().pending(today)).unwrap_or_default();
            dates
                .into_iter()
                .filter(move |d| from.is_some_and(|f| *d >= f))
                .map(|d| (s.id.clone(), d))
        })
        .collect())
}

pub fn catch_up(c: &dyn Writing, id: &str, date: Date, today: Date, now: i64) -> AppResult<bool> {
    // Someone may have answered it since it was read.
    let s = find(c, id)?;
    if s.automatic_from.is_none() || !is_open(&s, date, today) {
        return Ok(false);
    }
    let amount = s.price(date);
    let has_candidate = !c.matching_charges(&s, date, amount)?.is_empty();
    if issue(c, &s, date, has_candidate)?.is_some() {
        return Ok(false);
    }
    record(c, &s, date, date, amount, now)?;
    Ok(true)
}
