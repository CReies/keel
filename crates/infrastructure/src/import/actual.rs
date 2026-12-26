//! Import from the copy exported by Actual Budget.
//!
//! Statements rule: each account comes in up to where its last statement reaches and, on the
//! dates they cover, whatever is missing from them is left out and shown.

use super::reading::{self, RowKeys};
use super::{Comparison, Effect, MAX_SIZE, Record, reading::account_for};
use crate::accounts::{self, AccountKind, NewAccount};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::{AppState, backups, cards};
use axum::{
    Json,
    extract::{Multipart, multipart::MultipartError},
};
use jiff::civil::Date;
use keel_application::categories::{self, CategoryKind, CategoryReads};
use keel_application::reconciliation::ReconciliationReads;
use keel_application::transactions::{self, TransactionInput, TransactionWrites};
use keel_domain::money::Currency;
use keel_domain::reconciliation::days;
use keel_domain::statements::{self, Product, Row, Statement};
use keel_domain::text::normalize;
use keel_domain::transactions::{Split, TransactionKind};
use rusqlite::{Connection, MAIN_DB, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use std::cell::RefCell;
use std::collections::{BTreeSet, HashMap, HashSet};
use std::io::{Cursor, Read};
use ts_rs::TS;
use uuid::Uuid;

#[derive(Default, Deserialize, TS)]
#[ts(export)]
pub struct ActualOptions {
    pub statements: Vec<Statement>,
    /// Empty so that Keel makes a proposal.
    pub accounts: Vec<AccountTarget>,
}

#[derive(Clone, Serialize, Deserialize, TS)]
#[ts(export)]
pub struct AccountTarget {
    /// Identifier in Actual.
    pub key: String,
    pub product: Option<Product>,
    /// Up to which date it comes in. If the account has statements, the last one rules.
    #[ts(type = "string | null")]
    pub to: Option<Date>,
    pub target: Target,
}

#[derive(Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(tag = "action", rename_all = "snake_case")]
#[ts(export)]
pub enum Target {
    Use { account_id: String },
    Create { name: String, kind: AccountKind },
    Skip,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ActualImport {
    pub accounts: Vec<ActualAccount>,
    pub new_categories: Vec<String>,
    pub created: usize,
    pub already_imported: usize,
    /// Transactions with a zero amount, which are not imported.
    pub zero_amounts: usize,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ActualAccount {
    /// Its name in Actual.
    pub name: String,
    pub target: AccountTarget,
    pub has_statements: bool,
    pub included: usize,
    /// Transactions after the limit date, which are left out.
    pub after: usize,
    /// One balance per statement.
    pub comparisons: Vec<Comparison>,
    /// As of the limit date.
    pub actual_balance: i64,
    pub keel_balance: i64,
    /// They were in the statement and not in Actual: they are created.
    pub statement_only: Vec<Row>,
    /// They were in Actual and not in the statement: they do not come in.
    pub actual_only: Vec<Row>,
    /// The statement does not list them, but its balance only matches with them: they come in.
    pub confirmed_by_balance: Vec<Row>,
    #[ts(type = "Array<[string, string]>")]
    pub gaps: Vec<(Date, Date)>,
}

struct SourceAccount {
    id: String,
    name: String,
    off_budget: bool,
}

struct SourceCategory {
    name: String,
    group: String,
    kind: CategoryKind,
}

struct Tx {
    id: String,
    account: String,
    category: Option<String>,
    amount: i64,
    payee: String,
    note: String,
    date: Date,
    pair: Option<String>,
    cleared: bool,
    initial: bool,
    splits: Vec<Tx>,
}

/// What is used from the Actual database.
struct Ledger {
    accounts: Vec<SourceAccount>,
    categories: HashMap<String, SourceCategory>,
    /// From oldest to newest.
    txs: Vec<Tx>,
}

fn foreign<E: std::fmt::Display>(e: E) -> ApiError {
    tracing::debug!(detail = %e, "Actual export rejected");
    ApiError::Invalid(ErrorCode::NotActualExport)
}

impl Ledger {
    fn read(zip: &[u8]) -> ApiResult<Self> {
        let mut zip = zip::ZipArchive::new(Cursor::new(zip)).map_err(foreign)?;
        let file = zip.by_name("db.sqlite").map_err(foreign)?;
        let mut data = vec![];
        let limit = 4 * MAX_SIZE as u64;
        file.take(limit + 1).read_to_end(&mut data).map_err(foreign)?;
        if data.len() as u64 > limit {
            return Err(ApiError::Invalid(ErrorCode::ActualTooLarge));
        }
        if data.len() < 100 {
            return Err(foreign("empty database"));
        }
        // A WAL-mode database cannot be opened from memory: this copy is flagged as a regular one.
        data[18] = 1;
        data[19] = 1;
        let mut c = Connection::open_in_memory()?;
        c.deserialize_read_exact(MAIN_DB, data.as_slice(), data.len(), true).map_err(foreign)?;
        drop(data);
        Self::show(&c).map_err(foreign)
    }

    fn show(c: &Connection) -> rusqlite::Result<Self> {
        let accounts = c
            .prepare(
                "SELECT id, name, coalesce(offbudget, 0) FROM accounts
                 WHERE tombstone = 0 ORDER BY offbudget, sort_order, name",
            )?
            .query_map([], |f| {
                Ok(SourceAccount { id: f.get(0)?, name: f.get(1)?, off_budget: f.get(2)? })
            })?
            .collect::<Result<_, _>>()?;
        let categories = c
            .prepare(
                "SELECT k.id, k.name, coalesce(g.name, ''), coalesce(k.is_income, 0)
                 FROM categories k LEFT JOIN category_groups g ON g.id = k.cat_group
                 WHERE k.tombstone = 0",
            )?
            .query_map([], |f| {
                let income: bool = f.get(3)?;
                let kind = if income { CategoryKind::Income } else { CategoryKind::Expense };
                Ok((f.get(0)?, SourceCategory { name: f.get(1)?, group: f.get(2)?, kind }))
            })?
            .collect::<Result<_, _>>()?;
        let mut txs: Vec<Tx> = vec![];
        let mut children: Vec<(String, Tx)> = vec![];
        let mut s = c.prepare(
            "SELECT t.id, t.account, t.category, t.amount, coalesce(p.name, t.imported_payee, ''),
                    coalesce(t.notes, ''), t.date, t.transfer_id, coalesce(t.cleared, 0),
                    coalesce(t.starting_balance_flag, 0),
                    CASE WHEN t.is_child = 1 THEN t.parent_id END
             FROM v_transactions t LEFT JOIN v_payees p ON p.id = t.payee
             WHERE t.account IS NOT NULL
             ORDER BY t.date, t.starting_balance_flag DESC, t.sort_order, t.id",
        )?;
        let mut rows = s.query([])?;
        while let Some(f) = rows.next()? {
            let day: i32 = f.get(6)?;
            let number = |n: i32| i8::try_from(n).unwrap_or(0);
            let date = i16::try_from(day / 10_000)
                .ok()
                .and_then(|a| Date::new(a, number(day / 100 % 100), number(day % 100)).ok())
                .ok_or(rusqlite::Error::InvalidQuery)?;
            let tx = Tx {
                id: f.get(0)?,
                account: f.get(1)?,
                category: f.get(2)?,
                amount: f.get(3)?,
                payee: f.get(4)?,
                note: f.get(5)?,
                date,
                pair: f.get(7)?,
                cleared: f.get(8)?,
                initial: f.get(9)?,
                splits: vec![],
            };
            match f.get(10)? {
                Some(parent) => children.push((parent, tx)),
                None => txs.push(tx),
            }
        }
        let place: HashMap<String, usize> =
            txs.iter().enumerate().map(|(i, t)| (t.id.clone(), i)).collect();
        for (parent, child) in children {
            if let Some(i) = place.get(&parent) {
                txs[*i].splits.push(child);
            }
        }
        Ok(Self { accounts, categories, txs })
    }

    fn of<'a>(&'a self, account: &'a str) -> impl Iterator<Item = &'a Tx> {
        self.txs.iter().filter(move |t| t.account == account)
    }

    /// By its category or, if it has none, by the sign.
    fn kind_of(&self, t: &Tx) -> TransactionKind {
        let category = t.category.as_ref().and_then(|k| self.categories.get(k));
        match category.map(|k| k.kind) {
            Some(CategoryKind::Income) => TransactionKind::Income,
            Some(CategoryKind::Expense) => TransactionKind::Expense,
            None if t.amount < 0 => TransactionKind::Expense,
            None => TransactionKind::Income,
        }
    }
}

type ByProduct = HashMap<Product, Vec<Statement>>;

fn group(statements: Vec<Statement>) -> ByProduct {
    let mut groups = ByProduct::new();
    for e in statements {
        groups.entry(e.product).or_default().push(e);
    }
    groups.into_iter().map(|(p, l)| (p, statements::sort(l))).collect()
}

/// The date up to which every account has statements. Cards cut off on another day, so they
/// only count when there is nothing else.
fn common_date(statements: &ByProduct) -> Option<Date> {
    let end = |with_rows: bool| {
        statements
            .values()
            .filter_map(|l| l.last())
            .filter(|e| e.card.is_none() == with_rows)
            .map(|e| e.to)
            .min()
    };
    end(true).or_else(|| end(false))
}

fn propose(
    c: &Connection,
    ledger: &Ledger,
    statements: &ByProduct,
) -> ApiResult<Vec<AccountTarget>> {
    let common = common_date(statements);
    ledger
        .accounts
        .iter()
        .map(|a| {
            let product = Product::by_name(&a.name);
            let last = product.and_then(|p| statements.get(&p)?.last()).map(|e| e.to);
            let to = last.or(common);
            let prior = super::entity(c, "actual", "account", &a.id)?;
            let by_name = || -> ApiResult<Option<String>> {
                Ok(c.query_row(
                    "SELECT id FROM accounts WHERE name = ?1 COLLATE NOCASE AND archived = 0",
                    [&a.name],
                    |f| f.get(0),
                )
                .optional()?)
            };
            let known = match prior {
                Some(id) => Some(id),
                None => match by_name()? {
                    Some(id) => Some(id),
                    None => product.map(|p| account_for(c, p)).transpose()?.flatten(),
                },
            };
            let is_empty_account = !ledger.of(&a.id).any(|t| to.is_none_or(|h| t.date <= h));
            let target = match known {
                Some(account_id) => Target::Use { account_id },
                None if is_empty_account => Target::Skip,
                None => Target::Create { name: a.name.clone(), kind: likely_kind(a) },
            };
            Ok(AccountTarget { key: a.id.clone(), product, to, target })
        })
        .collect()
}

fn likely_kind(a: &SourceAccount) -> AccountKind {
    let n = normalize(&a.name);
    let has = |words: &[&str]| words.iter().any(|p| n.contains(p));
    if has(&["cdt", "trii", "fondo", "inversion"]) {
        AccountKind::Investment
    } else if has(&["tarjeta", "card", "credito"]) {
        AccountKind::Card
    } else if has(&["nequi", "daviplata", "rappi"]) {
        AccountKind::Wallet
    } else if has(&["efectivo", "cash"]) {
        AccountKind::Cash
    } else if a.off_budget {
        AccountKind::Platform
    } else {
        AccountKind::Bank
    }
}

/// An Actual account against its statements.
#[derive(Default)]
struct Crosscheck<'a> {
    /// Actual transaction and statement row that are the same thing.
    pairs: HashMap<&'a str, &'a Row>,
    statement_only: Vec<&'a Row>,
    actual_only: Vec<&'a Tx>,
    by_balance: Vec<&'a Tx>,
    /// The ones that were really the opening balance.
    openings: Vec<&'a Tx>,
    opening_balance: i64,
}

fn crosscheck<'a>(statements: &'a [Statement], txs: &[&'a Tx]) -> Crosscheck<'a> {
    let mut crosscheck = Crosscheck::default();
    let (openings, mut free): (Vec<&Tx>, Vec<&Tx>) = txs.iter().partition(|t| t.initial);
    crosscheck.opening_balance = openings.iter().map(|t| t.amount).sum();
    crosscheck.openings = openings;
    // For cards only the balance of each cutoff is known.
    let Some(first) = statements.first().filter(|_| statements.iter().any(|e| !e.rows.is_empty()))
    else {
        return crosscheck;
    };
    let initial = first.opening_balance();
    if initial != 0 && crosscheck.openings.is_empty() {
        if let Some(i) = free.iter().position(|t| t.amount == initial && t.date <= first.from) {
            crosscheck.openings.push(free.remove(i));
        }
        if !free.iter().any(|t| t.date < first.from) {
            crosscheck.opening_balance = initial;
        }
    }
    let mut missing: Vec<(&Statement, &Row)> =
        statements.iter().flat_map(|e| e.rows.iter().map(move |f| (e, f))).collect();
    // Exact dates first; at the end, any within the same statement.
    for tolerance in [0, 1, 3, 7, 31] {
        missing.retain(|(e, f)| {
            let distance = |t: &Tx| days(t.date, f.date).abs();
            let best = free
                .iter()
                .enumerate()
                .filter(|(_, t)| t.amount == f.amount && distance(t) <= tolerance)
                .filter(|(_, t)| tolerance < 31 || (e.from..=e.to).contains(&t.date))
                .min_by_key(|(_, t)| distance(t))
                .map(|(i, _)| i);
            if let Some(i) = best {
                crosscheck.pairs.insert(&free.remove(i).id, f);
            }
            best.is_none()
        });
    }
    crosscheck.statement_only = missing.into_iter().map(|(_, f)| f).collect();
    // Only what falls within a period with a statement is contradicted.
    let mut extras: Vec<&Tx> = free
        .into_iter()
        .filter(|t| statements.iter().any(|e| (e.from..=e.to).contains(&t.date)))
        .collect();
    let unexplained: i64 = statements.iter().map(|e| e.unexplained).sum();
    if unexplained != 0 {
        if extras.iter().map(|t| t.amount).sum::<i64>() == unexplained {
            crosscheck.by_balance = std::mem::take(&mut extras);
        } else if let Some(i) = extras.iter().position(|t| t.amount == unexplained) {
            crosscheck.by_balance = vec![extras.remove(i)];
        }
    }
    crosscheck.actual_only = extras;
    crosscheck
}

async fn read_form(mut m: Multipart) -> ApiResult<(String, Vec<u8>, ActualOptions)> {
    let broken = |e: MultipartError| {
        tracing::debug!(detail = %e, "form rejected");
        ApiError::Invalid(ErrorCode::UploadFailed)
    };
    let (mut file, mut options) = (None, ActualOptions::default());
    while let Some(field) = m.next_field().await.map_err(broken)? {
        match field.name() {
            Some("file") => {
                let name = field.file_name().unwrap_or("Actual").to_owned();
                file = Some((name, field.bytes().await.map_err(broken)?.to_vec()));
            }
            Some("options") => {
                let data = field.bytes().await.map_err(broken)?;
                options = serde_json::from_slice(&data)
                    .map_err(|_| ApiError::Invalid(ErrorCode::InvalidData))?;
            }
            _ => {}
        }
    }
    let (name, data) = file.ok_or(ApiError::Invalid(ErrorCode::MissingFile))?;
    Ok((name, data, options))
}

pub async fn preview(e: AppState, form: Multipart) -> ApiResult<Json<ActualImport>> {
    let (name, data, options) = read_form(form).await?;
    let now = e.clock.seconds();
    e.db.preview(move |c| Ok(Json(import(c, &name, &data, options, now)?))).await
}

pub async fn confirm(e: AppState, form: Multipart) -> ApiResult<Json<ActualImport>> {
    let (name, data, options) = read_form(form).await?;
    backups::before(&e, "import").await?;
    let now = e.clock.seconds();
    e.db.write(move |c| Ok(Json(import(c, &name, &data, options, now)?))).await
}

/// An account ready to receive transactions.
struct Prepared<'a> {
    target: AccountTarget,
    account_id: Option<String>,
    statements: &'a [Statement],
    crosscheck: Crosscheck<'a>,
}

impl Prepared<'_> {
    fn reaches(&self, t: &Tx) -> bool {
        self.target.to.is_none_or(|h| t.date <= h)
    }

    /// It is not an opening balance, nor does a statement contradict it.
    fn counts(&self, t: &Tx) -> bool {
        let within = |l: &[&Tx]| l.iter().any(|x| x.id == t.id);
        self.account_id.is_some()
            && !within(&self.crosscheck.actual_only)
            && !within(&self.crosscheck.openings)
    }
}

struct Job<'a> {
    r: Record<'a>,
    ledger: &'a Ledger,
    prepared: HashMap<&'a str, Prepared<'a>>,
    categories: RefCell<HashMap<String, String>>,
    created: RefCell<BTreeSet<String>>,
}

pub fn import(
    c: &Connection,
    file: &str,
    data: &[u8],
    options: ActualOptions,
    now: i64,
) -> ApiResult<ActualImport> {
    let ledger = Ledger::read(data)?;
    let statements = group(options.statements);
    let targets = if options.accounts.is_empty() {
        propose(c, &ledger, &statements)?
    } else {
        options.accounts
    };
    let r = Record::open(c, "actual", file, now)?;

    let mut prepared = HashMap::new();
    for a in &ledger.accounts {
        let Some(mut target) = targets.iter().find(|d| d.key == a.id).cloned() else {
            continue;
        };
        let own_statements: &[Statement] =
            target.product.and_then(|p| statements.get(&p)).map_or(&[], Vec::as_slice);
        if let Some(last) = own_statements.last() {
            target.to = Some(last.to);
        }
        let to = target.to;
        let txs: Vec<&Tx> = ledger.of(&a.id).filter(|t| to.is_none_or(|h| t.date <= h)).collect();
        let crosscheck = crosscheck(own_statements, &txs);
        let account_id = open_account(&r, a, &target, own_statements, &crosscheck, &txs)?;
        if let (Some(p), Some(id), false) = (target.product, &account_id, own_statements.is_empty())
        {
            reading::remember_product(&r, p, id)?;
        }
        prepared.insert(
            a.id.as_str(),
            Prepared { target, account_id, statements: own_statements, crosscheck },
        );
    }

    let t = Job {
        r,
        ledger: &ledger,
        prepared,
        categories: RefCell::default(),
        created: RefCell::default(),
    };
    let (created, already_imported, zero_amounts) = t.transactions()?;
    t.save_cards()?;
    let accounts = t.close()?;
    Ok(ActualImport {
        accounts,
        new_categories: t.created.into_inner().into_iter().collect(),
        created,
        already_imported,
        zero_amounts,
    })
}

fn open_account(
    r: &Record,
    a: &SourceAccount,
    target: &AccountTarget,
    statements: &[Statement],
    crosscheck: &Crosscheck,
    txs: &[&Tx],
) -> ApiResult<Option<String>> {
    let (name, kind) = match &target.target {
        Target::Skip => return Ok(None),
        Target::Use { account_id } => {
            accounts::for_rules(&Sqlite(r.c), account_id)?;
            r.record("actual", "account", &a.id, account_id, Effect::Linked, None)?;
            return Ok(Some(account_id.clone()));
        }
        Target::Create { name, kind } => (name.clone(), *kind),
    };
    let first = statements.first().map(|e| e.from).into_iter().chain(txs.first().map(|t| t.date));
    let opening_date = first.min().or(target.to).ok_or_else(|| {
        ApiError::Invalid(ErrorCode::AccountWithoutTransactions { name: name.clone() })
    })?;
    let id = Uuid::now_v7().to_string();
    let new = NewAccount {
        id: id.clone(),
        name,
        kind,
        currency: Currency::Cop,
        // Actual already brings each 4x1000 as a transaction: it is not calculated again.
        charges_gmf: false,
        opening_balance: crosscheck.opening_balance,
        opening_date,
    };
    accounts::insert(r.c, &new, r.now)?;
    r.record("actual", "account", &a.id, &id, Effect::Created, None)?;
    Ok(Some(id))
}

/// A transaction to be created and the Actual transactions it stands for.
struct Pending<'a> {
    input: TransactionInput,
    sides: Vec<&'a Tx>,
}

impl<'a> Job<'a> {
    fn comes_in(&self, t: &Tx) -> bool {
        self.prepared.get(t.account.as_str()).is_some_and(|p| p.counts(t) && p.reaches(t))
    }

    fn account_id(&self, t: &Tx) -> Option<String> {
        self.prepared.get(t.account.as_str()).filter(|p| p.counts(t))?.account_id.clone()
    }

    fn transactions(&self) -> ApiResult<(usize, usize, usize)> {
        let by_id: HashMap<&str, &Tx> =
            self.ledger.txs.iter().map(|t| (t.id.as_str(), t)).collect();
        let mut seen: HashSet<&str> = HashSet::new();
        let (mut created, mut already_imported, mut zero_amounts) = (0, 0, 0);
        let mut keys = RowKeys::default();
        for t in &self.ledger.txs {
            let pair = t.pair.as_deref().and_then(|p| by_id.get(p)).copied();
            if seen.contains(t.id.as_str())
                || !(self.comes_in(t) || pair.is_some_and(|p| self.comes_in(p)))
            {
                continue;
            }
            if t.amount == 0 && t.splits.is_empty() {
                zero_amounts += 1;
                continue;
            }
            for p in self.prepare(t, pair)? {
                seen.extend(p.sides.iter().map(|l| l.id.as_str()));
                if self.save(p, &mut keys)? {
                    created += 1;
                } else {
                    already_imported += 1;
                }
            }
        }
        let mut rows: Vec<_> = self
            .ledger
            .accounts
            .iter()
            .filter_map(|a| self.prepared.get(a.id.as_str()))
            .filter_map(|p| Some((p.account_id.as_ref()?, p)))
            .flat_map(|(id, p)| p.crosscheck.statement_only.iter().map(move |f| (id, *f)))
            .collect();
        // Those of the cards go last: a payment looks for the money that left the bank.
        rows.sort_by_key(|(_, f)| f.nature.is_some());
        for (account, f) in rows {
            let key = keys.of(account, f);
            let (status, _) = reading::register(&self.r, account, f, &key, false)?;
            if status == reading::RowStatus::New {
                created += 1;
            }
        }
        Ok((created, already_imported, zero_amounts))
    }

    /// A transfer joins its two sides; if one does not come in, the other stays as expense or income.
    fn prepare(&self, t: &'a Tx, pair: Option<&'a Tx>) -> ApiResult<Vec<Pending<'a>>> {
        if let Some(pair) = pair.filter(|p| p.amount == -t.amount) {
            if let (Some(one), Some(other)) = (self.account_id(t), self.account_id(pair))
                && one != other
            {
                let (outflow, inflow) = if t.amount < 0 { (t, pair) } else { (pair, t) };
                let (source, target) = if t.amount < 0 { (one, other) } else { (other, one) };
                let note = if outflow.note.is_empty() { &inflow.note } else { &outflow.note };
                let mut input = TransactionInput::new(
                    Uuid::now_v7().to_string(),
                    outflow.date,
                    TransactionKind::Transfer,
                    source,
                    inflow.amount,
                );
                input.to_account_id = Some(target);
                input.to_date = Some(inflow.date).filter(|f| *f != outflow.date);
                (input.description, input.note) = texts("", note);
                return Ok(vec![Pending { input, sides: vec![outflow, inflow] }]);
            }
            return [t, pair]
                .into_iter()
                .filter(|x| self.comes_in(x))
                .map(|x| self.simple(x, &x.account, &[x]))
                .collect();
        }
        let kinds: HashSet<_> = t.splits.iter().map(|p| self.ledger.kind_of(p).code()).collect();
        // Mixing expenses and income in one transaction is not allowed: they are kept apart.
        if kinds.len() > 1 || t.splits.iter().any(|p| p.pair.is_some()) {
            return t
                .splits
                .iter()
                .filter(|p| p.amount != 0)
                .map(|p| self.simple(p, &t.account, &[p, t]))
                .collect();
        }
        Ok(vec![self.simple(t, &t.account, &[t])?])
    }

    fn simple(&self, t: &'a Tx, account: &str, sides: &[&'a Tx]) -> ApiResult<Pending<'a>> {
        let account_id = self
            .prepared
            .get(account)
            .and_then(|p| p.account_id.clone())
            .ok_or_else(|| ApiError::Internal("account without a target".into()))?;
        let splits: Vec<&Tx> = t.splits.iter().filter(|p| p.amount != 0).collect();
        let kind = self.ledger.kind_of(splits.first().copied().unwrap_or(t));
        let sign = if kind == TransactionKind::Expense { -1 } else { 1 };
        let mut input = TransactionInput::new(
            Uuid::now_v7().to_string(),
            t.date,
            kind,
            account_id,
            sign * t.amount,
        );
        let note = if t.note.is_empty() {
            let notes: Vec<&str> =
                splits.iter().map(|p| p.note.as_str()).filter(|n| !n.is_empty()).collect();
            notes.join(" / ")
        } else {
            t.note.clone()
        };
        (input.description, input.note) = texts(&t.payee, &note);
        if splits.len() > 1 {
            input.splits = splits
                .iter()
                .map(|p| Ok(Split { category_id: self.category(p)?, amount: sign * p.amount }))
                .collect::<ApiResult<_>>()?;
        } else {
            input.category_id = self.category(splits.first().copied().unwrap_or(t))?;
        }
        Ok(Pending { input, sides: sides.to_vec() })
    }

    /// `true` if it was created. A matching transaction recorded by hand is reused.
    fn save(&self, p: Pending, keys: &mut RowKeys) -> ApiResult<bool> {
        let key = &p.sides[0].id;
        let mut prior = None;
        for l in &p.sides {
            // The parent of a split purchase is shared by its separated parts.
            if l.splits.is_empty() || l.id == *key {
                prior = prior.or(self.r.find("actual", "transaction", &l.id)?);
            }
        }
        let (id, created) = match prior {
            Some(id) => (id, false),
            None => match self.same_as(&p.input)? {
                Some(id) => {
                    self.record_sides(&p, &id, Effect::Linked)?;
                    (id, false)
                }
                None => {
                    transactions::record(&Sqlite(self.r.c), &p.input, self.r.now)?;
                    self.record_sides(&p, &p.input.id, Effect::Created)?;
                    (p.input.id.clone(), true)
                }
            },
        };
        for l in &p.sides {
            let Some(prepared) = self.prepared.get(l.account.as_str()) else { continue };
            let Some(account_id) = &prepared.account_id else { continue };
            if let Some(f) = prepared.crosscheck.pairs.get(l.id.as_str()) {
                let key = keys.of(account_id, f);
                self.r.record("reading", "transaction", &key, &id, Effect::Linked, None)?;
                Sqlite(self.r.c).verify(&id, account_id, true)?;
            } else if created && l.cleared && prepared.statements.is_empty() {
                Sqlite(self.r.c).verify(&id, account_id, true)?;
            }
        }
        Ok(created)
    }

    fn record_sides(&self, p: &Pending, id: &str, effect: Effect) -> ApiResult<()> {
        p.sides
            .iter()
            .try_for_each(|l| self.r.record("actual", "transaction", &l.id, id, effect, None))
    }

    /// A transaction with the same date, account, kind and amount that did not come from Actual.
    fn same_as(&self, d: &TransactionInput) -> ApiResult<Option<String>> {
        let amount = if d.kind == TransactionKind::Income { d.amount } else { -d.amount };
        Ok(self
            .r
            .c
            .prepare_cached(
                "SELECT m.id FROM transactions m
                 JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
                 WHERE m.deleted_at IS NULL AND m.date = ?1 AND m.kind = ?2 AND p.account_id = ?3
                   AND NOT EXISTS (SELECT 1 FROM imported i
                                   WHERE i.entity_id = m.id AND i.source = 'actual')
                 GROUP BY m.id HAVING sum(p.amount) = ?4 LIMIT 1",
            )?
            .query_row(params![d.date.to_string(), d.kind.code(), d.account_id, amount], |f| {
                f.get(0)
            })
            .optional()?)
    }

    fn category(&self, t: &Tx) -> ApiResult<Option<String>> {
        let Some((key, k)) =
            t.category.as_ref().and_then(|id| Some((id, self.ledger.categories.get(id)?)))
        else {
            return Ok(None);
        };
        if let Some(id) = self.categories.borrow().get(key) {
            return Ok(Some(id.clone()));
        }
        let existing = Sqlite(self.r.c).categories()?;
        let named = |name: &str| {
            let n = normalize(name);
            existing.iter().find(|x| x.kind == k.kind && !x.system && normalize(&x.name) == n)
        };
        let prior = self
            .r
            .find("actual", "category", key)?
            .filter(|id| existing.iter().any(|x| x.id == *id));
        // The same name may be in several places: the one inside its group goes first.
        let group = named(&k.group).filter(|x| x.parent_id.is_none());
        let inside = group.and_then(|g| {
            let n = normalize(&k.name);
            existing.iter().find(|x| {
                x.parent_id.as_ref() == Some(&g.id) && !x.system && normalize(&x.name) == n
            })
        });
        let found = inside.or_else(|| named(&k.name));
        let id = match prior.or_else(|| found.map(|x| x.id.clone())) {
            Some(id) => id,
            None => {
                let parent = group.map(|x| x.id.as_str());
                let id = categories::add(&Sqlite(self.r.c), &k.name, k.kind, parent)?.id;
                self.r.record("actual", "category", key, &id, Effect::Created, None)?;
                self.created.borrow_mut().insert(k.name.clone());
                id
            }
        };
        self.categories.borrow_mut().insert(key.clone(), id.clone());
        Ok(Some(id))
    }

    fn save_cards(&self) -> ApiResult<()> {
        for p in self.prepared.values() {
            if let (Some(id), Some(product)) = (&p.account_id, p.target.product) {
                let list: Vec<_> = p.statements.iter().filter_map(|e| e.card.as_ref()).collect();
                cards::statements::save_imported(&self.r, id, product, &list)?;
            }
        }
        Ok(())
    }

    fn close(&self) -> ApiResult<Vec<ActualAccount>> {
        let row = |t: &&Tx| {
            let (description, _) = texts(&t.payee, &t.note);
            Row { date: t.date, description, amount: t.amount, nature: None }
        };
        self.ledger
            .accounts
            .iter()
            .filter_map(|a| Some((a, self.prepared.get(a.id.as_str())?)))
            .map(|(a, p)| {
                let to = p.target.to.unwrap_or(Date::constant(2100, 12, 31));
                let mut comparisons = vec![];
                let mut keel_balance = 0;
                if let Some(id) = &p.account_id {
                    for e in p.statements {
                        comparisons.push(self.r.compare(id, e.to, e.final_balance)?);
                    }
                    keel_balance = Sqlite(self.r.c).balance_at(id, to)?;
                }
                Ok(ActualAccount {
                    name: a.name.clone(),
                    target: p.target.clone(),
                    has_statements: !p.statements.is_empty(),
                    included: self.ledger.of(&a.id).filter(|t| self.comes_in(t)).count(),
                    after: self.ledger.of(&a.id).filter(|t| !p.reaches(t)).count(),
                    comparisons,
                    actual_balance: self
                        .ledger
                        .of(&a.id)
                        .filter(|t| p.reaches(t))
                        .map(|t| t.amount)
                        .sum(),
                    keel_balance,
                    statement_only: p
                        .crosscheck
                        .statement_only
                        .iter()
                        .map(|f| (*f).clone())
                        .collect(),
                    actual_only: p.crosscheck.actual_only.iter().map(row).collect(),
                    confirmed_by_balance: p.crosscheck.by_balance.iter().map(row).collect(),
                    gaps: statements::gaps(p.statements),
                })
            })
            .collect()
    }
}

/// Short description and note. Without a payee, the note serves as the description.
fn texts(payee: &str, note: &str) -> (String, String) {
    let note: String = note.trim().chars().take(2000).collect();
    let payee: String = payee.trim().chars().take(200).collect();
    if !payee.is_empty() {
        return (payee, note);
    }
    let first_line = note.lines().next().unwrap_or_default();
    if first_line.chars().count() <= 80 {
        let rest = if first_line == note { String::new() } else { note.clone() };
        return (first_line.to_owned(), rest);
    }
    let short: String = first_line.chars().take(79).collect();
    // It is cut at a whole word.
    let short = short.rsplit_once(' ').map_or(short.as_str(), |(before, _)| before);
    (format!("{short}…"), note)
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    fn tx(id: &str, day: i8, amount: i64) -> Tx {
        Tx {
            id: id.into(),
            account: "a".into(),
            category: None,
            amount,
            payee: String::new(),
            note: String::new(),
            date: date(2027, 3, day),
            pair: None,
            cleared: false,
            initial: false,
            splits: vec![],
        }
    }

    fn statement(initial: i64, amounts: &[(i8, i64)], unexplained: i64) -> Statement {
        let rows: Vec<Row> = amounts
            .iter()
            .map(|(d, m)| Row {
                date: date(2027, 3, *d),
                description: "x".into(),
                amount: *m,
                nature: None,
            })
            .collect();
        Statement {
            product: Product::Nequi,
            from: date(2027, 3, 1),
            to: date(2027, 3, 31),
            final_balance: initial + rows.iter().map(|f| f.amount).sum::<i64>() + unexplained,
            rows,
            unexplained,
            card: None,
        }
    }

    fn ids(l: &[&Tx]) -> Vec<String> {
        l.iter().map(|t| t.id.clone()).collect()
    }

    #[test]
    fn the_statement_rules_over_actual() {
        let e = [statement(0, &[(5, -10), (5, -10), (20, 70)], 0)];
        let t = [tx("a", 5, -10), tx("b", 6, -10), tx("c", 9, 33)];
        let c = crosscheck(&e, &t.iter().collect::<Vec<_>>());
        assert_eq!(c.pairs.len(), 2);
        assert_eq!(c.statement_only.iter().map(|f| f.amount).collect::<Vec<_>>(), [70]);
        assert_eq!(ids(&c.actual_only), ["c"]);
    }

    #[test]
    fn keeps_what_explains_the_statement_balance() {
        let e = [statement(0, &[(5, -10)], -66)];
        let t = [tx("a", 5, -10), tx("b", 30, -66)];
        let c = crosscheck(&e, &t.iter().collect::<Vec<_>>());
        assert_eq!((ids(&c.by_balance), c.actual_only.len()), (vec!["b".to_owned()], 0));
        let t = [tx("a", 5, -10), tx("b", 30, -66), tx("c", 30, 4)];
        let c = crosscheck(&e, &t.iter().collect::<Vec<_>>());
        assert_eq!((ids(&c.by_balance), ids(&c.actual_only)), (vec!["b".into()], vec!["c".into()]));
    }

    #[test]
    fn the_statement_opening_balance_is_not_counted_as_income() {
        let e = [statement(500, &[(5, -10)], 0)];
        let t = [tx("a", 1, 500), tx("b", 5, -10)];
        let c = crosscheck(&e, &t.iter().collect::<Vec<_>>());
        assert_eq!((ids(&c.openings), c.opening_balance), (vec!["a".to_owned()], 500));
        assert!(c.actual_only.is_empty());
    }

    #[test]
    fn shortens_long_notes_without_losing_them() {
        assert_eq!(texts("", "Corta"), ("Corta".into(), String::new()));
        assert_eq!(texts("Store", "Corta"), ("Store".into(), "Corta".into()));
        let long = "palabra ".repeat(20);
        let (d, n) = texts("", &long);
        assert!(d.ends_with("palabra…") && d.chars().count() <= 80);
        assert_eq!(n, long.trim());
    }
}
