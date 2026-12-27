use super::*;

fn check_terms(terms: &CdtTerms, today: Date) -> AppResult<String> {
    if !terms.is_valid() {
        return Err(AppError::Invalid(ErrorCode::InvalidCdtTerms));
    }
    check_past(terms.opened, today)?;
    serde_json::to_string(terms).map_err(|e| AppError::Internal(e.to_string()))
}

fn fund(
    c: &dyn Writing,
    f: &Funding,
    name: &str,
    terms: &CdtTerms,
    account: &str,
    now: i64,
) -> AppResult<String> {
    let money = Move {
        id: &f.transaction_id,
        date: terms.opened,
        from: &f.account_id,
        to: account,
        amount: terms.principal,
        charges_gmf: f.charges_gmf,
        description: format!("Apertura de CDT: {name}"),
    };
    transfer(c, money, &f.account_id, now)
}

fn current(c: &dyn Writing, id: &str, version: i64, today: Date) -> AppResult<CdtView> {
    let cdt = find(c, id, today)?;
    if cdt.version != version {
        return Err(AppError::Conflict(ErrorCode::InvestmentChanged));
    }
    Ok(cdt)
}

fn require_open(cdt: &CdtView) -> AppResult<()> {
    if cdt.closing.is_some() {
        return Err(AppError::Conflict(ErrorCode::CdtClosed));
    }
    Ok(())
}

fn require_not_renewed(cdt: &CdtView) -> AppResult<()> {
    if cdt.closing.as_ref().is_some_and(|end| end.renewed_into.is_some()) {
        return Err(AppError::Conflict(ErrorCode::CdtRenewed));
    }
    Ok(())
}

fn check_receipt(cdt: &CdtView, date: Date, amount: i64, today: Date) -> AppResult<()> {
    check_past(date, today)?;
    if amount <= 0 {
        return Err(AppError::Invalid(ErrorCode::AmountNotPositive));
    }
    if amount > MAX_AMOUNT {
        return Err(AppError::Invalid(ErrorCode::AmountTooLarge));
    }
    if date < cdt.terms.opened {
        return Err(AppError::Invalid(ErrorCode::InvalidDate));
    }
    Ok(())
}

/// The transfer to the account where it arrived, if it left the investment account.
fn deliver(
    c: &dyn Writing,
    cdt: &CdtView,
    r: &CdtReceipt,
    what: &str,
    now: i64,
) -> AppResult<Option<String>> {
    let Some(to) = r.to_account_id.as_deref().filter(|to| *to != cdt.account_id) else {
        return Ok(None);
    };
    let money = Move {
        id: &r.transaction_id,
        date: r.date,
        from: &cdt.account_id,
        to,
        amount: r.amount,
        charges_gmf: false,
        description: format!("{what}: {}", cdt.name),
    };
    transfer(c, money, to, now).map(Some)
}

/// Interest received on one of its dates. Repeating it changes nothing.
pub fn create(c: &dyn Writing, d: NewCdt, today: Date, now: i64) -> AppResult<CdtView> {
    let (id, name) = (check_id(&d.id)?, check_name(&d.name)?);
    let terms = check_terms(&d.terms, today)?;
    if c.has_cdt(&id)? {
        return find(c, &id, today);
    }
    let account = d.place.open(c, d.terms.opened, today, now)?;
    let transaction = match &d.funding {
        Some(f) => Some(fund(c, f, &name, &d.terms, &account.id, now)?),
        None => None,
    };
    c.insert_cdt(&id, &account.id, &name, &terms, transaction, now)?;
    find(c, &id, today)
}

pub fn edit(c: &dyn Writing, id: String, d: CdtEdit, today: Date, now: i64) -> AppResult<CdtView> {
    let name = check_name(&d.name)?;
    let terms = check_terms(&d.terms, today)?;
    let cdt = current(c, &id, d.version, today)?;
    if cdt.terms != d.terms {
        require_open(&cdt)?;
        let dates: Vec<Date> = d.terms.payments().iter().map(|p| p.date).collect();
        let kept = |r: &ReceivedInterest| r.date < d.terms.maturity && dates.contains(&r.date);
        if !cdt.received.iter().all(kept) {
            return Err(AppError::Conflict(ErrorCode::CdtHasPayments));
        }
    }
    // The transfer that funded it follows its amount and its day.
    let moved = (cdt.terms.principal, cdt.terms.opened) != (d.terms.principal, d.terms.opened);
    let source = c.cdt_source(cdt.transaction_id.as_deref())?;
    if let (true, Some((account_id, charges_gmf))) = (moved, source) {
        take_back(c, cdt.transaction_id.as_deref(), now)?;
        let transaction_id = uuid::Uuid::now_v7().to_string();
        let f = Funding { transaction_id, account_id, charges_gmf };
        let new = fund(c, &f, &name, &d.terms, &cdt.account_id, now)?;
        c.set_cdt_funding(&id, &new)?;
    }
    c.edit_cdt(&id, &name, &terms)?;
    find(c, &id, today)
}

pub fn delete(c: &dyn Writing, id: String, version: i64, today: Date, now: i64) -> AppResult<()> {
    let cdt = current(c, &id, version, today)?;
    require_not_renewed(&cdt)?;
    let payments = cdt.received.iter().map(|r| &r.transaction_id);
    for t in payments.chain([&cdt.transaction_id, &cdt.closed_transaction_id]) {
        take_back(c, t.as_deref(), now)?;
    }
    if let Some(previous) = &cdt.renewed_from {
        c.reopen_cdt(previous)?;
    }
    c.remove_cdt(&id)
}

pub fn receive(
    c: &dyn Writing,
    id: String,
    date: Date,
    d: CdtReceipt,
    today: Date,
    now: i64,
) -> AppResult<CdtView> {
    let cdt = find(c, &id, today)?;
    if cdt.received.iter().any(|r| r.date == date && r.amount == d.amount) {
        return Ok(cdt);
    }
    require_open(&cdt)?;
    if !cdt.pending.iter().any(|p| p.date == date) {
        return Err(AppError::Conflict(ErrorCode::CdtPaymentNotPending));
    }
    check_receipt(&cdt, d.date, d.amount, today)?;
    let transaction = deliver(c, &cdt, &d, "Intereses de CDT", now)?;
    c.receive_interest(&id, date, &d, transaction)?;
    find(c, &id, today)
}

pub fn forget_payment(
    c: &dyn Writing,
    id: String,
    date: Date,
    today: Date,
    now: i64,
) -> AppResult<CdtView> {
    let cdt = find(c, &id, today)?;
    require_open(&cdt)?;
    if let Some(r) = cdt.received.iter().find(|r| r.date == date) {
        take_back(c, r.transaction_id.as_deref(), now)?;
        c.remove_interest(&id, date)?;
    }
    find(c, &id, today)
}

pub fn close(
    c: &dyn Writing,
    id: String,
    d: CdtReceipt,
    today: Date,
    now: i64,
) -> AppResult<CdtView> {
    let cdt = find(c, &id, today)?;
    let same = |end: &CdtClosing| {
        end.date == d.date && end.amount == d.amount && end.renewed_into.is_none()
    };
    if cdt.closing.as_ref().is_some_and(same) {
        return Ok(cdt);
    }
    check_closing(&cdt, d.date, d.amount, today)?;
    let transaction = deliver(c, &cdt, &d, "Vencimiento de CDT", now)?;
    c.end_cdt(&id, d.date, d.amount, transaction)?;
    find(c, &id, today)
}

pub fn reopen(c: &dyn Writing, id: String, today: Date, now: i64) -> AppResult<CdtView> {
    let cdt = find(c, &id, today)?;
    require_not_renewed(&cdt)?;
    if cdt.closing.is_some() {
        take_back(c, cdt.closed_transaction_id.as_deref(), now)?;
        c.reopen_cdt(&id)?;
    }
    find(c, &id, today)
}

pub fn renew(
    c: &dyn Writing,
    id: String,
    d: CdtRenewal,
    today: Date,
    now: i64,
) -> AppResult<CdtView> {
    let (new, name) = (check_id(&d.id)?, check_name(&d.name)?);
    let terms = check_terms(&d.terms, today)?;
    if c.has_cdt(&new)? {
        return find(c, &new, today);
    }
    let cdt = find(c, &id, today)?;
    holder(c, &cdt.account_id, today)?;
    check_closing(&cdt, d.date, d.amount, today)?;
    if d.terms.opened < d.date {
        return Err(AppError::Invalid(ErrorCode::InvalidCdtTerms));
    }
    c.end_cdt(&id, d.date, d.amount, None)?;
    c.renew_cdt(&new, &cdt.account_id, &name, &terms, &id, now)?;
    find(c, &new, today)
}

fn check_closing(cdt: &CdtView, date: Date, amount: i64, today: Date) -> AppResult<()> {
    require_open(cdt)?;
    if cdt.pending.iter().any(|p| p.date <= date) {
        return Err(AppError::Conflict(ErrorCode::CdtPaymentsPending));
    }
    check_receipt(cdt, date, amount, today)
}
