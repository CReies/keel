//! What was bought, sold and received.

use super::{AssetTarget, Import, Item, OperationStatus, PlatformLog, PlatformReading};
use super::{ReadOperation, assets};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::import::Effect;
use crate::investments::assets::{AssetView, NewAsset, OperationInput, OperationView};
use crate::investments::check_past;
use keel_domain::investments::holding::{HoldingError, Operation, OperationKind, position};
use keel_domain::investments::platforms::AssetKind;
use keel_domain::investments::statement::{InvestmentStatement, StatedOperation};
use std::collections::{BTreeMap, HashMap};

/// Days that a person can be off when recording one by hand.
const NEAR: i32 = 3;

/// One of the statement, with its place among all of them and what tells it apart from the others.
struct Stated<'a> {
    position: usize,
    key: String,
    operation: &'a StatedOperation,
}

impl<L: PlatformLog> Import<'_, L> {
    pub(super) fn operations(
        &self,
        statements: &[InvestmentStatement],
        d: &PlatformReading,
    ) -> AppResult<Vec<ReadOperation>> {
        let all = statements.iter().flat_map(|s| &s.operations);
        let mut results: Vec<ReadOperation> = all
            .clone()
            .map(|o| ReadOperation { operation: o.clone(), status: OperationStatus::Skipped })
            .collect();
        let kinds: HashMap<&str, AssetKind> =
            statements.iter().flat_map(|s| &s.assets).map(|a| (a.code.as_str(), a.kind)).collect();
        for (code, list) in self.by_asset(all) {
            let target = d.assets.iter().find(|t| t.code == code);
            let target = target.ok_or(AppError::Invalid(ErrorCode::InvalidData))?;
            let kind = kinds.get(code).copied().unwrap_or(AssetKind::Stock);
            let wanted = list.into_iter().filter(|s| !d.skip_operations.contains(&s.position));
            for (position, status) in self.asset(target, kind, d, wanted.collect())? {
                results[position].status = status;
            }
            if self.c.has_asset(&target.asset_id)? {
                let platform = statements[0].platform.code();
                self.log.link(Item::AssetCode, &format!("{platform}|{code}"), &target.asset_id)?;
            }
        }
        Ok(results)
    }

    /// Two identical ones on the same day are told apart by their order.
    fn by_asset<'s>(
        &self,
        all: impl Iterator<Item = &'s StatedOperation>,
    ) -> BTreeMap<&'s str, Vec<Stated<'s>>> {
        let mut seen: HashMap<String, usize> = HashMap::new();
        let mut assets: BTreeMap<&str, Vec<Stated>> = BTreeMap::new();
        for (position, o) in all.enumerate() {
            let (kind, code) = (o.kind.code(), &o.asset);
            let base =
                format!("{}|{code}|{}|{kind}|{}|{}", self.account, o.date, o.units, o.amount);
            let n = seen.entry(base.clone()).or_default();
            *n += 1;
            let key = format!("{base}|{n}");
            assets.entry(code).or_default().push(Stated { position, key, operation: o });
        }
        assets
    }

    fn asset(
        &self,
        target: &AssetTarget,
        kind: AssetKind,
        d: &PlatformReading,
        list: Vec<Stated>,
    ) -> AppResult<Vec<(usize, OperationStatus)>> {
        let saved = self.c.operations(&target.asset_id)?;
        let (mut done, mut new) = (vec![], vec![]);
        for s in list {
            check_past(s.operation.date, self.today)?;
            if self.log.found(Item::Operation, &s.key)?.is_some() {
                done.push((s.position, OperationStatus::AlreadyImported));
            } else if let Some(id) = self.recorded(&saved, s.operation)? {
                self.log.note(Item::Operation, &s.key, &id, Effect::Linked)?;
                done.push((s.position, OperationStatus::Matches));
            } else {
                new.push(s);
            }
        }
        let (enter, missing) = that_fit(assets::rules(&saved), new)?;
        done.extend(missing.iter().map(|s| (s.position, OperationStatus::MissingUnits)));
        if enter.is_empty() {
            return Ok(done);
        }
        let asset = self.open_asset(target, kind, d)?;
        for s in enter {
            self.save(&asset, &s)?;
            done.push((s.position, OperationStatus::New));
        }
        Ok(done)
    }

    /// The same thing recorded by hand, that no statement has taken yet.
    fn recorded(&self, saved: &[OperationView], o: &StatedOperation) -> AppResult<Option<String>> {
        let near = |v: &OperationView| (v.date - o.date).get_days().abs() <= NEAR;
        let same = |v: &OperationView| {
            v.kind == o.kind
                && v.units == o.units
                && (o.kind != OperationKind::Dividend || v.amount == o.amount)
        };
        for v in saved.iter().filter(|v| near(v) && same(v)) {
            if !self.log.is_claimed(&v.id)? {
                return Ok(Some(v.id.clone()));
            }
        }
        Ok(None)
    }

    fn open_asset(
        &self,
        target: &AssetTarget,
        kind: AssetKind,
        d: &PlatformReading,
    ) -> AppResult<AssetView> {
        let not_found = || AppError::NotFound(ErrorCode::AssetNotFound);
        if self.c.has_asset(&target.asset_id)? {
            let asset = assets::show(self.c, target.asset_id.clone(), self.today)?.asset;
            // One of another account would receive money that is not there.
            return Some(asset).filter(|a| a.account_id == self.account).ok_or_else(not_found);
        }
        let new = NewAsset {
            id: target.asset_id.clone(),
            place: d.place.clone(),
            name: target.name.clone().ok_or_else(not_found)?,
            kind,
            fund_code: None,
            quote: None,
        };
        let asset = assets::create(self.c, new, self.today, self.now)?.asset;
        self.log.note(Item::Asset, &asset.id, &asset.id, Effect::Created)?;
        Ok(asset)
    }

    fn save(&self, asset: &AssetView, s: &Stated) -> AppResult<()> {
        let StatedOperation { date, kind, units, amount, fee, .. } = *s.operation;
        let id = self.log.new_id();
        let fx = assets::rate_for(self.c, asset.currency, None, date)?;
        let d = OperationInput { id: id.clone(), version: 0, date, kind, units, amount, fee, fx };
        self.c.save_operation(&asset.id, &id, &d, fx, self.now)?;
        self.log.note(Item::Operation, &s.key, &id, Effect::Created)
    }
}

/// Separates those that can come in from the sales of what Keel does not have.
fn that_fit<'a>(
    mut known: Vec<Operation>,
    mut new: Vec<Stated<'a>>,
) -> AppResult<(Vec<Stated<'a>>, Vec<Stated<'a>>)> {
    // Within a day, what comes in goes first.
    new.sort_by_key(|s| (s.operation.date, s.operation.kind));
    let mut whole = known.clone();
    whole.extend(new.iter().map(|s| s.operation.operation(None)));
    if position(&whole).is_ok() {
        return Ok((new, vec![]));
    }
    let (mut enter, mut missing) = (vec![], vec![]);
    for s in new {
        known.push(s.operation.operation(None));
        match position(&known) {
            Ok(_) => enter.push(s),
            Err(HoldingError::NotEnoughUnits(_)) => {
                known.pop();
                missing.push(s);
            }
            Err(e) => return Err(e.into()),
        }
    }
    Ok((enter, missing))
}
