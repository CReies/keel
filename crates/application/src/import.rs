use crate::{
    cards,
    error::{AppError, AppResult, ErrorCode},
    transactions::Transaction,
};
use jiff::{ToSpan, civil::Date};
use keel_domain::{
    cards::CardNature,
    statements::{CardStatement, Product, Row},
    text::normalize,
    transactions::TransactionKind,
};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use ts_rs::TS;

pub mod actual;

/// Identity of each row. Two identical purchases on the same day are told apart by their order.
#[derive(Default)]
pub struct RowKeys(HashMap<String, usize>);

impl RowKeys {
    pub fn of(&mut self, account_id: &str, f: &Row) -> String {
        let base = format!("{account_id}|{}|{}|{}", f.date, f.amount, normalize(&f.description));
        let n = self.0.entry(base.clone()).or_default();
        *n += 1;
        format!("{base}|{n}")
    }
}

/// What the import did with each thing. Being able to undo it depends on this.
#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Effect {
    Created,
    /// It already existed: only the link is remembered.
    Linked,
    /// It already existed and became confirmed by the bank.
    Verified,
    /// It was an expense or income and became a transfer.
    Converted,
}

impl Effect {
    pub fn code(self) -> &'static str {
        match self {
            Self::Created => "created",
            Self::Linked => "linked",
            Self::Verified => "verified",
            Self::Converted => "converted",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum RowStatus {
    New,
    /// Came in with an earlier import.
    AlreadyImported,
    /// Belongs to a transaction recorded by hand: it gets confirmed.
    Matches,
    /// It is the other half of a transaction in another account.
    Transfer,
    Skipped,
}

pub trait RowRegistration {
    fn imported(&self, key: &str) -> AppResult<Option<String>>;
    fn matching(&self, account_id: &str, row: &Row) -> AppResult<Option<(String, bool)>>;
    fn opposite(&self, account_id: &str, row: &Row) -> AppResult<Option<(String, String)>>;
    fn join(&self, id: &str, account_id: &str, row: &Row) -> AppResult<()>;
    fn create(&self, account_id: &str, row: &Row) -> AppResult<String>;
    fn confirm(
        &self,
        account_id: &str,
        key: &str,
        id: &str,
        effect: Effect,
        detail: Option<&str>,
    ) -> AppResult<()>;
}

/// Recognizes the row or creates its transaction, and leaves it confirmed in the account.
pub fn register(
    r: &impl RowRegistration,
    account_id: &str,
    row: &Row,
    key: &str,
    separate: bool,
) -> AppResult<(RowStatus, String)> {
    if let Some(id) = r.imported(key)? {
        return Ok((RowStatus::AlreadyImported, id));
    }
    let (status, id, effect, detail) =
        if let Some((id, verified)) = if separate { None } else { r.matching(account_id, row)? } {
            let effect = if verified { Effect::Linked } else { Effect::Verified };
            (RowStatus::Matches, id, effect, None)
        } else if let Some((id, kind)) =
            if separate || !can_join(row) { None } else { r.opposite(account_id, row)? }
        {
            r.join(&id, account_id, row)?;
            (RowStatus::Transfer, id, Effect::Converted, Some(kind))
        } else {
            (RowStatus::New, r.create(account_id, row)?, Effect::Created, None)
        };
    r.confirm(account_id, key, &id, effect, detail.as_deref())?;
    Ok((status, id))
}

pub fn around(f: Date) -> AppResult<(String, String)> {
    let error = |_| AppError::Invalid(ErrorCode::InvalidDate);
    let from = f.checked_sub(3.days()).map_err(error)?;
    Ok((from.to_string(), f.checked_add(3.days()).map_err(error)?.to_string()))
}

/// On a card, only a payment or an advance has its other half in another account.
fn can_join(f: &Row) -> bool {
    f.nature.is_none_or(|n| matches!(n, CardNature::Payment | CardNature::Advance))
}

pub fn transaction_amount(f: &Row) -> (TransactionKind, i64) {
    match f.nature {
        // It leaves an account that is not known yet: it is neither income nor an expense.
        Some(CardNature::Payment) => (TransactionKind::Adjustment, f.amount),
        // It subtracts from what was spent.
        Some(CardNature::Refund) => (TransactionKind::Expense, -f.amount),
        _ if f.amount < 0 => (TransactionKind::Expense, -f.amount),
        _ => (TransactionKind::Income, f.amount),
    }
}

pub fn transaction_category(
    c: &dyn crate::Reading,
    category_id: Option<String>,
    f: &Row,
) -> AppResult<Option<String>> {
    let category_id = match (category_id, f.nature) {
        (_, Some(CardNature::Payment)) => None,
        (None, Some(nature)) => cards::statements::category_for(c, nature)?,
        (known, _) => known,
    };
    Ok(category_id)
}

pub fn transfer_sides<T>(amount: i64, new: T, prior: T) -> (T, T) {
    if amount < 0 { (new, prior) } else { (prior, new) }
}

/// What the bank says on a date against what Keel gives.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Comparison {
    #[ts(type = "string")]
    pub to: Date,
    pub bank: i64,
    pub keel: i64,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct Cutoff {
    #[ts(type = "string")]
    to: Date,
    balance: i64,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct Reading {
    pub account_id: String,
    pub product: Option<Product>,
    pub rows: Vec<Row>,
    /// Bank balances to compare against.
    pub cutoffs: Vec<Cutoff>,
    /// Positions of the rows that are not imported.
    #[serde(default)]
    pub skip: Vec<usize>,
    /// Positions that come in as a new transaction even if they resemble another.
    #[serde(default)]
    pub separate: Vec<usize>,
    /// Of a card, the statements the rows come from, in the same order.
    #[serde(default)]
    #[ts(as = "Option<Vec<CardStatement>>", optional)]
    pub cards: Vec<CardStatement>,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct Readings {
    pub file: String,
    readings: Vec<Reading>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ReadRow {
    pub row: Row,
    pub status: RowStatus,
    /// What it ended up as, unless it was skipped.
    pub transaction: Option<Transaction>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ReadingResult {
    pub account_id: String,
    pub rows: Vec<ReadRow>,
    pub comparisons: Vec<Comparison>,
}

pub trait ReadingImport: RowRegistration {
    fn check_account(&self, account_id: &str) -> AppResult<()>;
    fn remember_product(&self, product: Product, account_id: &str) -> AppResult<()>;
    fn transaction(&self, id: &str) -> AppResult<Transaction>;
    fn save_cards(
        &self,
        account_id: &str,
        product: Product,
        cards: &[&CardStatement],
    ) -> AppResult<()>;
    fn compare(&self, account_id: &str, to: Date, bank: i64) -> AppResult<Comparison>;
}

pub fn import_readings(log: &impl ReadingImport, d: &Readings) -> AppResult<Vec<ReadingResult>> {
    d.readings
        .iter()
        .map(|l| {
            log.check_account(&l.account_id)?;
            if let Some(p) = l.product {
                log.remember_product(p, &l.account_id)?;
            }
            let mut keys = RowKeys::default();
            let mut rows = Vec::with_capacity(l.rows.len());
            for (i, row) in l.rows.iter().enumerate() {
                let key = keys.of(&l.account_id, row);
                let (status, id) = if row.amount == 0 || l.skip.contains(&i) {
                    (RowStatus::Skipped, None)
                } else {
                    let (status, id) =
                        register(log, &l.account_id, row, &key, l.separate.contains(&i))?;
                    (status, Some(id))
                };
                let transaction = match (status, id) {
                    // It may have been deleted after being imported: it still does not come back in.
                    (RowStatus::AlreadyImported, Some(id)) => log.transaction(&id).ok(),
                    (_, Some(id)) => Some(log.transaction(&id)?),
                    (_, None) => None,
                };
                rows.push(ReadRow { row: row.clone(), status, transaction });
            }
            if let Some(p) = l.product {
                let list: Vec<&CardStatement> = l.cards.iter().collect();
                log.save_cards(&l.account_id, p, &list)?;
            }
            let comparisons = l
                .cutoffs
                .iter()
                .map(|x| log.compare(&l.account_id, x.to, x.balance))
                .collect::<AppResult<_>>()?;
            Ok(ReadingResult { account_id: l.account_id.clone(), rows, comparisons })
        })
        .collect()
}

pub struct LogEntry {
    pub kind: String,
    pub key: String,
    pub entity: String,
    pub effect: String,
    pub detail: Option<String>,
}

pub enum UndoTransaction<'a> {
    Delete,
    Separate,
    Unverify(&'a str),
    Keep,
}

impl LogEntry {
    pub fn undo_transaction(&self) -> UndoTransaction<'_> {
        match self.effect.as_str() {
            "created" => UndoTransaction::Delete,
            "converted" => UndoTransaction::Separate,
            "verified" => UndoTransaction::Unverify(self.account()),
            _ => UndoTransaction::Keep,
        }
    }

    pub fn account(&self) -> &str {
        self.key.split('|').next().unwrap_or_default()
    }

    pub fn closing(&self) -> Option<(&str, &str)> {
        self.key.split_once('|')
    }

    pub fn was_created(&self) -> bool {
        self.effect == "created"
    }
}
