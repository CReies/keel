use super::*;
/// Saves the statements that came with an import, already registered row by row.
pub fn save_imported(
    c: &dyn Writing,
    import_id: &str,
    account_id: &str,
    product: Product,
    statements: &[&CardStatement],
) -> AppResult<()> {
    let is_card = c.is_card(account_id)?;
    let Some(last) = statements.last().filter(|_| is_card) else { return Ok(()) };
    if c.card_settings(account_id)?.is_none() {
        let input = CardInput {
            version: 0,
            credit_limit: last.credit_limit.unwrap_or_default(),
            last4: last.last4.clone().unwrap_or_default(),
            terms: usual_terms(product, statements),
            rates: CardRates::default(),
        };
        save(c, account_id, &input, Some(import_id))?;
    }
    let mut keys = RowKeys::default();
    for s in statements {
        let exists = c.statement_imported(account_id, s.to)? == Some(true);
        if !exists {
            c.import_statement(account_id, s, import_id)?;
        }
        let mut used: HashSet<String> = HashSet::new();
        for (i, line) in (0_i64..).zip(&s.lines) {
            let known = if line.is_new {
                c.imported_charge(&keys.of(account_id, &line.row))?
            } else {
                earlier_purchase(c, account_id, line, &used)?
            };
            // It may have been deleted since.
            let transaction = match known {
                Some(id) if c.transaction_exists(&id)? => Some(id),
                _ => None,
            };
            if let Some(id) = &transaction {
                used.insert(id.clone());
                remember_detail(c, import_id, id, line)?;
            }
            if !exists {
                c.import_line(account_id, s.to, i, transaction.as_deref(), line)?;
            }
        }
    }
    Ok(())
}
/// The transaction of a purchase that is still being paid: the one an earlier statement gave it
/// or, failing that, one with its amount and about its date.
fn earlier_purchase(
    c: &dyn Writing,
    account_id: &str,
    l: &CardLine,
    used: &HashSet<String>,
) -> AppResult<Option<String>> {
    let error = |_| invalid(ErrorCode::InvalidDate);
    let from = l.row.date.checked_sub(3.days()).map_err(error)?;
    let to = l.row.date.checked_add(3.days()).map_err(error)?;
    let ids = c.earlier_purchases(account_id, l, from, to)?;
    Ok(ids.into_iter().find(|id| !used.contains(id)))
}

/// Completes the transaction with what the statement says. What the user wrote is kept.
fn remember_detail(c: &dyn Writing, import_id: &str, id: &str, l: &CardLine) -> AppResult<()> {
    let known = c.has_card_detail(id)?;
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
    c.import_card_detail(id, &detail, import_id)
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
pub fn revert_import(c: &dyn Writing, import_id: &str) -> AppResult<()> {
    c.revert_card_import(import_id)
}
