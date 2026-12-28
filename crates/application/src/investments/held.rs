//! What was held on a day, and what that did to the cash of its account.

use super::{assets, cdts};
use crate::Reading;
use crate::error::AppResult;
use jiff::civil::Date;
use keel_domain::money::sum;
use std::collections::HashMap;

/// How much each account is worth above or below the sum of its entries on a day, today or before.
pub fn revaluations(
    c: &dyn Reading,
    account: Option<&str>,
    today: Date,
) -> AppResult<HashMap<String, i64>> {
    let mut all: HashMap<String, i64> = HashMap::new();
    for (id, cash, value) in held(c, account, today)? {
        let total = all.entry(id).or_default();
        *total = sum([*total, cash, value])?;
    }
    Ok(all)
}

/// Of everything that was held on a day: its account, what it moved of its cash and its value.
fn held(c: &dyn Reading, account: Option<&str>, day: Date) -> AppResult<Vec<(String, i64, i64)>> {
    let opened = cdts::views(c, account, day)?.into_iter().filter(|x| x.terms.opened <= day);
    let cdts = opened.map(|x| (x.account_id, x.cash, x.value));
    let assets = assets::views(c, account, day)?.into_iter();
    Ok(cdts.chain(assets.map(|x| (x.account_id, x.cash, x.value))).collect())
}

/// What an account had without investing on a day.
pub(super) fn cash_on(c: &dyn Reading, account: &str, day: Date) -> AppResult<i64> {
    let moved = held(c, Some(account), day)?.into_iter().map(|(_, cash, _)| cash);
    Ok(sum(moved.chain([c.balance_at(account, day)?]))?)
}
