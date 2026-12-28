use crate::{accounts::AccountKind, categories::CategoryKind};
use jiff::civil::Date;
use keel_domain::{
    reconciliation::days,
    statements::{self, Product, Row, Statement},
    text::normalize,
};
use std::collections::HashMap;

pub struct SourceAccount {
    pub id: String,
    pub name: String,
    pub off_budget: bool,
}

pub struct SourceCategory {
    pub name: String,
    pub group: String,
    pub kind: CategoryKind,
}

pub struct Tx {
    pub id: String,
    pub account: String,
    pub category: Option<String>,
    pub amount: i64,
    pub payee: String,
    pub note: String,
    pub date: Date,
    pub pair: Option<String>,
    pub cleared: bool,
    pub initial: bool,
    pub splits: Vec<Tx>,
}

pub type ByProduct = HashMap<Product, Vec<Statement>>;

pub fn group(statements: Vec<Statement>) -> ByProduct {
    let mut groups = ByProduct::new();
    for e in statements {
        groups.entry(e.product.clone()).or_default().push(e);
    }
    groups.into_iter().map(|(p, l)| (p, statements::sort(l))).collect()
}

/// The date up to which every account has statements. Cards cut off on another day, so they
/// only count when there is nothing else.
pub fn common_date(statements: &ByProduct) -> Option<Date> {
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

pub fn likely_kind(a: &SourceAccount) -> AccountKind {
    let n = normalize(&a.name);
    let has = |words: &[&str]| words.iter().any(|p| n.contains(p));
    if has(&["cdt", "fondo", "inversion"]) {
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
pub struct Crosscheck<'a> {
    /// Actual transaction and statement row that are the same thing.
    pub pairs: HashMap<&'a str, &'a Row>,
    pub statement_only: Vec<&'a Row>,
    pub actual_only: Vec<&'a Tx>,
    pub by_balance: Vec<&'a Tx>,
    /// The ones that were really the opening balance.
    pub openings: Vec<&'a Tx>,
    pub opening_balance: i64,
}

pub fn crosscheck<'a>(statements: &'a [Statement], txs: &[&'a Tx]) -> Crosscheck<'a> {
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
