//! The statements of a platform: what was bought and sold, the money that went in and out, and
//! whether what it says there was is what Keel has.

mod model;
mod operations;
mod suggestions;

use super::{assets, held::cash_on};
use crate::Writing;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::import::{Comparison, Effect, RowKeys, RowRegistration, RowStatus, register};
use crate::transactions::Transaction;
use jiff::{ToSpan, civil::Date};
use keel_domain::cards::CardNature;
use keel_domain::investments::platforms::Platforms;
use keel_domain::investments::statement::{CashKind, CashRow, InvestmentStatement, StatedAsset};
use keel_domain::money::decimal::Decimal;
use keel_domain::statements::Row;
pub use model::*;
use std::collections::BTreeMap;
pub use suggestions::{account_named, asset_named, gaps, sort};

/// What an import remembers, besides the transactions.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Item {
    Account,
    Asset,
    Operation,
    /// The account of a platform.
    Platform,
    /// The asset that a platform calls by a code.
    AssetCode,
}

impl Item {
    pub fn code(self) -> &'static str {
        match self {
            Self::Account => "account",
            Self::Asset => "asset",
            Self::Operation => "operation",
            Self::Platform => "platform",
            Self::AssetCode => "asset_code",
        }
    }
}

pub trait PlatformLog: RowRegistration {
    fn new_id(&self) -> String;
    fn found(&self, item: Item, key: &str) -> AppResult<Option<String>>;
    /// If it already was, the first one is kept.
    fn note(&self, item: Item, key: &str, id: &str, effect: Effect) -> AppResult<()>;
    /// The last one is the one that counts.
    fn link(&self, item: Item, key: &str, id: &str) -> AppResult<()>;
    /// Whether some import already took that operation as its own.
    fn is_claimed(&self, operation: &str) -> AppResult<bool>;
    fn transaction(&self, id: &str) -> AppResult<Transaction>;
}

/// The import in progress.
struct Import<'a, L> {
    c: &'a dyn Writing,
    log: &'a L,
    today: Date,
    now: i64,
    account: String,
}

pub fn import(
    c: &dyn Writing,
    log: &impl PlatformLog,
    platforms: &Platforms,
    mut d: PlatformReading,
    (today, now): (Date, i64),
) -> AppResult<PlatformResult> {
    let invalid = || AppError::Invalid(ErrorCode::InvalidData);
    // They come from the device: they are checked again as if the plugin had just answered.
    let check = |s: InvestmentStatement| s.check(platforms).map_err(|_| invalid());
    let statements = d.statements.drain(..).map(check).collect::<AppResult<Vec<_>>>()?;
    let first = statements.first().ok_or_else(invalid)?;
    if statements.iter().any(|s| s.platform != first.platform) {
        return Err(invalid());
    }
    let platform = platforms.get(&first.platform).ok_or_else(invalid)?;
    if d.place.name.is_some() {
        d.place.currency = Some(platform.currency);
    }
    let is_new = !c.has_account(&d.place.account_id)?;
    let before = first.from.saturating_sub(1.days());
    let opening = first.opening_cash.unwrap_or_default();
    let account = d.place.open_with(c, opening, before, (today, now))?;
    if account.currency != platform.currency {
        return Err(invalid());
    }
    if is_new {
        log.note(Item::Account, &account.id, &account.id, Effect::Created)?;
    }
    log.link(Item::Platform, platform.code.code(), &account.id)?;
    let i = Import { c, log, today, now, account: account.id };
    let operations = i.operations(&statements, &d)?;
    let cash = i.cash(&statements, &d)?;
    let units = i.units(&statements, &d.assets)?;
    let stated = statements.iter().filter_map(|s| Some((s.to, s.final_cash?)));
    let comparisons = stated
        .map(|(to, bank)| Ok(Comparison { to, bank, keel: cash_on(c, &i.account, to)? }))
        .collect::<AppResult<_>>()?;
    Ok(PlatformResult { account_id: i.account, operations, cash, units, comparisons })
}

impl<L: PlatformLog> Import<'_, L> {
    fn cash(
        &self,
        statements: &[InvestmentStatement],
        d: &PlatformReading,
    ) -> AppResult<Vec<ReadCash>> {
        let mut keys = RowKeys::default();
        let rows = statements.iter().flat_map(|s| &s.cash).enumerate();
        rows.map(|(n, cash)| {
            let row = as_row(cash);
            let key = keys.of(&self.account, &row);
            let row_of = |status, transaction| ReadCash { row: cash.clone(), status, transaction };
            if row.amount == 0 || d.skip_cash.contains(&n) {
                return Ok(row_of(RowStatus::Skipped, None));
            }
            let separate = d.separate_cash.contains(&n);
            let (status, id) = register(self.log, &self.account, &row, &key, separate)?;
            let transaction = match self.log.transaction(&id) {
                // It may have been deleted after being imported: it still does not come back in.
                Err(_) if status == RowStatus::AlreadyImported => None,
                found => Some(found?),
            };
            Ok(row_of(status, transaction))
        })
        .collect()
    }

    fn units(
        &self,
        statements: &[InvestmentStatement],
        targets: &[AssetTarget],
    ) -> AppResult<Vec<UnitsComparison>> {
        let mut last: BTreeMap<&str, (Date, &StatedAsset, Decimal)> = BTreeMap::new();
        for (to, a) in statements.iter().flat_map(|s| s.assets.iter().map(|a| (s.to, a))) {
            if let Some(units) = a.units {
                last.insert(&a.code, (to, a, units));
            }
        }
        let compare = |(code, (to, a, platform)): (&str, (Date, &StatedAsset, Decimal))| {
            let target = targets.iter().find(|t| t.code == code);
            let keel = target.map_or(Ok(Decimal::ZERO), |t| self.units_on(&t.asset_id, to))?;
            let (code, name) = (code.to_owned(), a.name.clone());
            Ok(UnitsComparison { code, name, to, platform, keel })
        };
        last.into_iter().map(compare).collect()
    }

    fn units_on(&self, asset: &str, date: Date) -> AppResult<Decimal> {
        let mut list = assets::rules(&self.c.operations(asset)?);
        list.retain(|o| o.date <= date);
        Ok(keel_domain::investments::holding::position(&list)?.units)
    }
}

/// Money that comes from an account or goes to one is like the payment of a card: neither income nor
/// an expense, and its other half may be in the statement of a bank.
fn as_row(cash: &CashRow) -> Row {
    let nature = (cash.kind == CashKind::Transfer).then_some(CardNature::Payment);
    Row { date: cash.date, description: cash.description.clone(), amount: cash.amount, nature }
}
