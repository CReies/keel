use super::*;

fn check_fund(code: Option<&str>, kind: AssetKind) -> AppResult<()> {
    match code {
        Some(code) if kind != AssetKind::Fund || !prices::is_fund_code(code) => {
            Err(AppError::Invalid(ErrorCode::InvalidData))
        }
        _ => Ok(()),
    }
}

/// The price arrives from a single place.
fn check_quote(quote: Option<&AssetQuote>, fund: Option<&str>) -> AppResult<()> {
    match quote {
        Some(_) if fund.is_some() => Err(AppError::Invalid(ErrorCode::InvalidData)),
        Some(quote) => quote.check(),
        None => Ok(()),
    }
}

fn current(c: &dyn Writing, id: &str, version: i64, today: Date) -> AppResult<AssetView> {
    let asset = find(c, id, today)?;
    if asset.version != version {
        return Err(AppError::Conflict(ErrorCode::InvestmentChanged));
    }
    Ok(asset)
}

pub fn show(c: &dyn Reading, id: String, today: Date) -> AppResult<AssetDetail> {
    detail(c, &id, today)
}

pub fn create(c: &dyn Writing, d: NewAsset, today: Date, now: i64) -> AppResult<AssetDetail> {
    let (id, name) = (check_id(&d.id)?, check_name(&d.name)?);
    check_fund(d.fund_code.as_deref(), d.kind)?;
    check_quote(d.quote.as_ref(), d.fund_code.as_deref())?;
    if !c.has_asset(&id)? {
        let account = d.place.open(c, today, today, now)?;
        c.insert_asset(&id, &account.id, &name, &d, now)?;
    }
    detail(c, &id, today)
}

pub fn edit(c: &dyn Writing, id: String, d: AssetEdit, today: Date) -> AppResult<AssetDetail> {
    let name = check_name(&d.name)?;
    check_fund(d.fund_code.as_deref(), d.kind)?;
    let asset = current(c, &id, d.version, today)?;
    let quote = match &d.quote {
        SentQuote::Sent(quote) => quote.clone(),
        SentQuote::Missing => asset.quote.clone().filter(|_| d.fund_code.is_none()),
    };
    check_quote(quote.as_ref(), d.fund_code.as_deref())?;
    if asset.fund_code != d.fund_code || asset.quote != quote {
        // They belong to something else. What was typed by hand stays.
        c.clear_prices(&id)?;
    }
    c.edit_asset(&id, &name, &d, quote.as_ref())?;
    detail(c, &id, today)
}

pub fn delete(c: &dyn Writing, id: String, version: i64, today: Date) -> AppResult<()> {
    current(c, &id, version, today)?;
    if c.has_operations(&id)? {
        return Err(AppError::Conflict(ErrorCode::AssetHasOperations));
    }
    c.remove_asset(&id)
}

/// Whether what is left of its operations makes sense: nothing is sold without having it.
pub fn check_history(c: &dyn Reading, id: &str) -> AppResult<()> {
    position(&rules(&c.operations(id)?))?;
    Ok(())
}

/// How much of the main currency each unit is that day, if it is another one.
pub(in crate::investments) fn rate_for(
    c: &dyn Writing,
    currency: Currency,
    given: Option<Decimal>,
    date: Date,
) -> AppResult<Option<Decimal>> {
    match given {
        _ if currency == c.region()?.currency => Ok(None),
        Some(fx) if !fx.is_zero() => Ok(Some(fx)),
        _ => Ok(c.rate_on(currency, date)?.map(|r| r.rate)),
    }
}

pub fn operate(
    c: &dyn Writing,
    id: String,
    d: OperationInput,
    today: Date,
    now: i64,
) -> AppResult<AssetDetail> {
    let operation = check_id(&d.id)?;
    check_past(d.date, today)?;
    let asset = find(c, &id, today)?;
    crate::investments::holder(c, &asset.account_id, today)?;
    let saved = c.operation_version(&operation)?;
    match &saved {
        // The same request again: it was already saved.
        Some((owner, _)) if d.version == 0 && *owner == id => return detail(c, &id, today),
        Some((owner, version)) if *owner == id && *version == d.version => {}
        None if d.version == 0 => {}
        _ => return Err(AppError::Conflict(ErrorCode::InvestmentChanged)),
    }
    let fx = rate_for(c, asset.currency, d.fx, d.date)?;
    c.save_operation(&id, &operation, &d, fx, now)?;
    // Goes through the whole history again: a sale may be left without units.
    detail(c, &id, today)
}

pub fn delete_operation(
    c: &dyn Writing,
    id: String,
    operation: String,
    version: i64,
    today: Date,
) -> AppResult<AssetDetail> {
    let deleted = c.remove_operation(&id, &operation, version)?;
    if deleted == 0 {
        return Err(AppError::Conflict(ErrorCode::InvestmentChanged));
    }
    detail(c, &id, today)
}

pub fn save_price(
    c: &dyn Writing,
    id: String,
    d: AssetPriceInput,
    today: Date,
) -> AppResult<AssetDetail> {
    check_past(d.date, today)?;
    if d.price.is_zero() {
        return Err(AppError::Invalid(ErrorCode::InvalidPrice));
    }
    find(c, &id, today)?;
    c.save_asset_price(&id, &d)?;
    detail(c, &id, today)
}

pub fn delete_price(
    c: &dyn Writing,
    id: String,
    date: Date,
    today: Date,
) -> AppResult<AssetDetail> {
    c.remove_asset_price(&id, date)?;
    detail(c, &id, today)
}
