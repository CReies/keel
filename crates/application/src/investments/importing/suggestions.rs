//! What is offered before anyone chooses: the order of the statements, the account and the assets.

use crate::accounts::{Account, AccountKind};
use crate::investments::assets::AssetView;
use jiff::civil::Date;
use keel_domain::investments::platforms::Platform;
use keel_domain::investments::statement::{InvestmentStatement, StatedAsset};
use keel_domain::text::normalize;

/// From oldest to newest, one per period: the one that adds up.
pub fn sort(mut statements: Vec<InvestmentStatement>) -> Vec<InvestmentStatement> {
    statements.sort_by_key(|s| (s.from, s.unexplained != 0, std::cmp::Reverse(s.to)));
    statements.dedup_by_key(|s| s.from);
    statements
}

/// Between which dates a statement is missing: the cash of one does not carry into the next.
pub fn gaps(statements: &[InvestmentStatement]) -> Vec<(Date, Date)> {
    let broken = |a: &InvestmentStatement, b: &InvestmentStatement| {
        a.final_cash.zip(b.opening_cash).is_some_and(|(last, first)| last != first)
    };
    let pairs = statements.windows(2).filter(|p| broken(&p[0], &p[1]));
    pairs.map(|p| (p[0].to, p[1].from)).collect()
}

/// The only account that seems to be of the platform.
pub fn account_named<'a>(accounts: &'a [Account], platform: &Platform) -> Option<&'a Account> {
    let name = normalize(&platform.name);
    let mut found = accounts.iter().filter(|a| {
        a.kind == AccountKind::Investment
            && !a.archived
            && a.currency == platform.currency
            && normalize(&a.name) == name
    });
    let first = found.next();
    if found.next().is_none() { first } else { None }
}

/// The asset that has the name or the code that the platform says.
pub fn asset_named<'a>(assets: &'a [AssetView], stated: &StatedAsset) -> Option<&'a AssetView> {
    let named = |text: &str| {
        let text = normalize(text);
        assets.iter().find(|a| normalize(&a.name) == text)
    };
    named(&stated.name).or_else(|| named(&stated.code))
}
