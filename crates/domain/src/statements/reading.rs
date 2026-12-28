//! What a plugin says that a statement says. It is not believed: everything is checked, and whether
//! the balance adds up is calculated here.

use super::{CardLine, CardStatement, Product, Row, Statement};
use crate::banks::{Banks, ProductKind};
use crate::money::MAX_AMOUNT;
use jiff::{Span, ToSpan, civil::Date};
use serde::Deserialize;
use thiserror::Error;

pub(crate) const MAX_ROWS: usize = 10_000;
/// Longer than any bank writes. The description is part of what tells a row apart from the others.
const MAX_TEXT: usize = 500;
const MAX_INSTALLMENTS: u32 = 999;

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
pub struct ReadStatement {
    pub product: Product,
    pub from: Date,
    /// The last day it includes.
    pub to: Date,
    /// Empty if the bank does not print it. Then nobody can tell whether a row is missing.
    #[serde(default)]
    pub opening_balance: Option<i64>,
    #[serde(flatten)]
    pub content: Content,
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Content {
    Account { final_balance: i64, rows: Vec<Row> },
    Card(ReadCard),
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
pub struct ReadCard {
    pub due: Date,
    pub minimum: i64,
    pub total: i64,
    #[serde(default)]
    pub alternative: Option<i64>,
    #[serde(default)]
    pub interest: i64,
    #[serde(default)]
    pub late_interest: i64,
    #[serde(default)]
    pub credit_limit: Option<i64>,
    #[serde(default)]
    pub last4: Option<String>,
    pub lines: Vec<CardLine>,
}

/// Why a reading is not taken. Whoever makes the plugin sees it.
#[derive(Debug, Clone, PartialEq, Eq, Error)]
pub enum Flaw {
    #[error("the product `{0}` is not in plugin.json")]
    UnknownProduct(String),
    #[error("the product `{0}` is not of the kind that plugin.json says")]
    OtherKind(String),
    #[error("the period is not valid: it must have one year at most, between 2000 and 2100")]
    Period,
    #[error("a date is out of place: {0}")]
    Date(Date),
    #[error("an amount is out of range: {0}")]
    Amount(i64),
    #[error("there are more than {MAX_ROWS} rows")]
    TooManyRows,
    #[error("a line of a card does not say its nature: {0}")]
    NoNature(String),
    #[error("a purchase has too many installments")]
    Installments,
}

impl ReadStatement {
    /// The statement, once it is known to make sense.
    pub fn check(self, banks: &Banks) -> Result<Statement, Flaw> {
        let Self { product, from, to, opening_balance, content } = self;
        let kind =
            banks.get(&product).ok_or_else(|| Flaw::UnknownProduct(product.code().into()))?.kind;
        if matches!(content, Content::Card(_)) != (kind == ProductKind::Card) {
            return Err(Flaw::OtherKind(product.code().into()));
        }
        let period = check_period(from, to)?;
        amount(opening_balance.unwrap_or_default())?;
        let (final_balance, rows, card) = match content {
            Content::Account { final_balance, rows } => (final_balance, rows, None),
            Content::Card(read) => {
                let card = card(period, read)?;
                let new = card.lines.iter().filter(|l| l.is_new).map(|l| l.row.clone());
                (-card.total, new.collect(), Some(card))
            }
        };
        amount(final_balance)?;
        let rows = check_rows(period, rows, card.is_some())?;
        let explained: i128 = rows.iter().map(|r| i128::from(r.amount)).sum();
        let moved: i128 = rows.iter().map(|r| i128::from(r.amount.abs())).sum();
        let missing = |opening| i128::from(final_balance) - i128::from(opening) - explained;
        let unexplained = opening_balance.map_or(0, missing);
        // Without an opening balance, it follows from the rows: it has to be an amount too.
        for total in [moved, unexplained, i128::from(final_balance) - explained] {
            amount(i64::try_from(total).unwrap_or(i64::MAX))?;
        }
        let unexplained = i64::try_from(unexplained).unwrap_or_default();
        Ok(Statement { product, from, to, final_balance, rows, unexplained, card })
    }
}

fn after(date: Date, span: Span) -> Option<Date> {
    date.checked_add(span).ok()
}

pub(crate) fn check_period(from: Date, to: Date) -> Result<(Date, Date), Flaw> {
    let one_year = to >= from && after(from, 366.days()).is_some_and(|end| to <= end);
    if one_year && (2000..=2100).contains(&from.year()) {
        Ok((from, to))
    } else {
        Err(Flaw::Period)
    }
}

pub(crate) fn amount(cents: i64) -> Result<(), Flaw> {
    if (-MAX_AMOUNT..=MAX_AMOUNT).contains(&cents) { Ok(()) } else { Err(Flaw::Amount(cents)) }
}

pub(crate) fn positive(cents: i64) -> Result<(), Flaw> {
    if cents < 0 { Err(Flaw::Amount(cents)) } else { amount(cents) }
}

/// A bank can write a row a little late, never years away.
pub(crate) fn within((from, to): (Date, Date), before: Span, date: Date) -> Result<(), Flaw> {
    let start = after(from, -before).is_some_and(|start| date >= start);
    let end = after(to, 31.days()).is_some_and(|end| date <= end);
    if start && end { Ok(()) } else { Err(Flaw::Date(date)) }
}

pub(crate) fn clean(text: &str) -> String {
    let visible = text.trim().chars().map(|c| if c.is_control() { ' ' } else { c });
    visible.take(MAX_TEXT).collect()
}

fn check_rows(period: (Date, Date), rows: Vec<Row>, is_card: bool) -> Result<Vec<Row>, Flaw> {
    if rows.len() > MAX_ROWS {
        return Err(Flaw::TooManyRows);
    }
    let check = |row: Row| {
        within(period, 366.days(), row.date)?;
        amount(row.amount)?;
        let nature = row.nature.filter(|_| is_card);
        Ok(Row { description: clean(&row.description), nature, ..row })
    };
    rows.into_iter().map(check).collect()
}

fn card((from, to): (Date, Date), read: ReadCard) -> Result<CardStatement, Flaw> {
    let ReadCard { due, minimum, total, alternative, interest, late_interest, .. } = read;
    if due < to || after(to, 92.days()).is_none_or(|end| due > end) {
        return Err(Flaw::Date(due));
    }
    amount(total)?;
    let given = [alternative, read.credit_limit].into_iter().flatten();
    for cents in given.chain([minimum, interest, late_interest]) {
        positive(cents)?;
    }
    if read.lines.len() > MAX_ROWS {
        return Err(Flaw::TooManyRows);
    }
    let lines = read.lines.into_iter().map(|l| line((from, to), l)).collect::<Result<_, _>>()?;
    let is_last4 = |t: &String| t.len() == 4 && t.bytes().all(|b| b.is_ascii_digit());
    Ok(CardStatement {
        from,
        to,
        due,
        minimum,
        total,
        alternative,
        interest,
        late_interest,
        credit_limit: read.credit_limit,
        last4: read.last4.filter(is_last4),
        lines,
    })
}

fn line(period: (Date, Date), mut l: CardLine) -> Result<CardLine, Flaw> {
    l.row.description = clean(&l.row.description);
    if l.row.nature.is_none() {
        return Err(Flaw::NoNature(l.row.description));
    }
    // A purchase can take years to be paid.
    within(period, 10.years(), l.row.date)?;
    for cents in [l.row.amount, l.billed, l.remaining] {
        amount(cents)?;
    }
    if l.installment > MAX_INSTALLMENTS || l.installments > MAX_INSTALLMENTS {
        return Err(Flaw::Installments);
    }
    Ok(l)
}

#[cfg(test)]
mod tests;
