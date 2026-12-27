mod book;
mod definitions;
mod propose;
use super::model::Call;
use crate::categories::CategoryKind;
use crate::error::AppResult;
use crate::input::check_date;
use crate::transactions::TransactionFilter;
pub use book::Book;
pub use definitions::all;
use jiff::{ToSpan, civil::Date};
use keel_domain::money::Currency;
use keel_domain::transactions::TransactionKind;
use propose::propose;
pub use propose::{Proposed, refit};
use serde_json::Value;

pub trait Answers {
    fn balances(&self, book: &Book) -> AppResult<Value>;
    fn expenses(&self, book: &Book, from: Date, to: Date) -> AppResult<Value>;
    fn search(&self, book: &Book, f: &TransactionFilter) -> AppResult<Value>;
    fn upcoming(&self, book: &Book, from: Date, to: Date) -> AppResult<Value>;
    fn budgets(&self, book: &Book) -> AppResult<Value>;
    fn installments(&self, book: &Book) -> AppResult<Value>;
    fn savings(&self, book: &Book) -> AppResult<Value>;
}
pub enum Outcome {
    Answer(Value),
    Proposed(Box<Proposed>),
}

/// What goes back to the model when something does not fit. It is not an error of Keel.
pub type Told<T> = Result<T, String>;

/// Runs a tool. What it answers is only data of this person.
pub fn run(c: &impl Answers, book: &Book, call: &Call) -> AppResult<Told<Outcome>> {
    let a = &call.arguments;
    let told = match call.name.as_str() {
        "propose_transaction" => {
            return Ok(propose(book, a).map(|p| Outcome::Proposed(Box::new(p))));
        }
        "get_balances" => Ok(c.balances(book)?),
        "get_summary" => match range(a) {
            Ok((from, to)) => Ok(c.expenses(book, from, to)?),
            Err(e) => Err(e),
        },
        "search_transactions" => match filter(book, a) {
            Ok(f) => Ok(c.search(book, &f)?),
            Err(e) => Err(e),
        },
        "get_upcoming" => match range(a) {
            Ok((from, to)) if to <= from.saturating_add(400.days()) => {
                Ok(c.upcoming(book, from, to)?)
            }
            Ok(_) => Err("At most 400 days.".into()),
            Err(e) => Err(e),
        },
        "get_budgets" => Ok(c.budgets(book)?),
        "get_installments" => Ok(c.installments(book)?),
        "get_goals" => Ok(c.savings(book)?),
        _ => Err("There is no such tool.".into()),
    };
    Ok(told.map(Outcome::Answer))
}

fn text<'a>(a: &'a Value, name: &str) -> Option<&'a str> {
    a[name].as_str().map(str::trim).filter(|t| !t.is_empty())
}

fn date(a: &Value, name: &str) -> Told<Option<Date>> {
    let Some(t) = text(a, name) else { return Ok(None) };
    let date: Date = t.parse().map_err(|_| format!("{name} must be a date like 2026-12-24."))?;
    check_date(date).map_err(|_| format!("{name} is out of range."))?;
    Ok(Some(date))
}

fn range(a: &Value) -> Told<(Date, Date)> {
    match (date(a, "from")?, date(a, "to")?) {
        (Some(from), Some(to)) if from <= to => Ok((from, to)),
        _ => Err("Give from and to, in order.".into()),
    }
}

fn filter(book: &Book, a: &Value) -> Told<TransactionFilter> {
    let kind = match text(a, "kind") {
        None => None,
        Some(k) => Some(TransactionKind::from_code(k).ok_or("kind is not valid.")?),
    };
    let category = text(a, "category").map(|n| {
        book.category(n, CategoryKind::Expense).or_else(|_| book.category(n, CategoryKind::Income))
    });
    Ok(TransactionFilter {
        text: text(a, "text").map(str::to_owned),
        account_id: text(a, "account").map(|n| book.account(n)).transpose()?.map(|x| x.id.clone()),
        category_id: category.transpose()?.map(|k| k.id.clone()),
        kind,
        from: date(a, "from")?,
        to: date(a, "to")?,
        limit: Some(20),
        ..TransactionFilter::default()
    })
}

/// "COP 25000.00": exact, and never mistaken for cents.
pub fn money(cents: i64, currency: Currency) -> String {
    let sign = if cents < 0 { "-" } else { "" };
    let n = cents.unsigned_abs();
    format!("{} {sign}{}.{:02}", currency.code(), n / 100, n % 100)
}
