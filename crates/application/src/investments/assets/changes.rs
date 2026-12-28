use super::*;

fn check_fund(code: Option<&str>, kind: AssetKind) -> AppResult<()> {
    match code {
        Some(code) if kind != AssetKind::Fund || !prices::is_fund_code(code) => {
            Err(AppError::Invalid(ErrorCode::InvalidData))
        }
        _ => Ok(()),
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
    if asset.fund_code != d.fund_code {
        // They belong to another fund. What was typed by hand stays.
        c.clear_prices(&id)?;
    }
    c.edit_asset(&id, &name, &d)?;
    detail(c, &id, today)
}

pub fn delete(c: &dyn Writing, id: String, version: i64, today: Date) -> AppResult<()> {
    current(c, &id, version, today)?;
    if c.has_operations(&id)? {
        return Err(AppError::Conflict(ErrorCode::AssetHasOperations));
    }
    c.remove_asset(&id)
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
    let main = c.region()?.currency;
    let fx = match (asset.currency, d.fx) {
        (own, _) if own == main => None,
        (_, Some(fx)) if !fx.is_zero() => Some(fx),
        (currency, _) => c.rate_on(currency, d.date)?.map(|r| r.rate),
    };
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
