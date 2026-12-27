//! Rows read from a statement or a CSV.

use super::{Comparison, Effect, Record, entity};
use crate::error::ApiResult;
use crate::sqlite::Sqlite;
use crate::web::JsonBody;
use crate::{AppState, backups};
use axum::Json;
use jiff::civil::Date;
use keel_application::transactions::{self, Transaction, TransactionInput, TransactionWrites};
use keel_application::{accounts, cards};
use keel_application::{
    error::AppResult,
    import::{self as application, RowRegistration},
};
use keel_domain::statements::{self, CardStatement, Product, Row, Statement};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use ts_rs::TS;
use uuid::Uuid;

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct StatementText {
    file: String,
    lines: Vec<String>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ParsedStatements {
    pub products: Vec<ProductStatements>,
    /// Files that are not a known statement.
    pub unread: Vec<String>,
}

#[derive(Serialize, TS)]
#[ts(export)]
pub struct ProductStatements {
    pub product: Product,
    /// The Keel account it belongs to, if recognized.
    pub account_id: Option<String>,
    /// One per period, from oldest to newest.
    pub statements: Vec<Statement>,
    pub duplicates: usize,
    /// A statement is missing between these dates.
    #[ts(type = "Array<[string, string]>")]
    pub gaps: Vec<(Date, Date)>,
}

/// Recognizes the statements among the texts sent. Saves nothing.
pub async fn read_statements(
    e: AppState,
    JsonBody(texts): JsonBody<Vec<StatementText>>,
) -> ApiResult<Json<ParsedStatements>> {
    e.db.read(move |c| {
        let mut unread = vec![];
        let mut groups: BTreeMap<&str, Vec<Statement>> = BTreeMap::new();
        for t in texts {
            match statements::read(&t.lines) {
                Some(x) => groups.entry(x.product.code()).or_default().push(x),
                None => unread.push(t.file),
            }
        }
        let products = groups
            .into_values()
            .map(|list| {
                let (product, total) = (list[0].product, list.len());
                let statements = statements::sort(list);
                Ok(ProductStatements {
                    product,
                    account_id: account_for(c, product)?,
                    duplicates: total - statements.len(),
                    gaps: statements::gaps(&statements),
                    statements,
                })
            })
            .collect::<ApiResult<_>>()?;
        Ok(Json(ParsedStatements { products, unread }))
    })
    .await
}

/// The account used last time or, failing that, the one named after the product.
pub fn account_for(c: &Connection, product: Product) -> ApiResult<Option<String>> {
    if let Some(id) = entity(c, "reading", "product", product.code())? {
        return Ok(Some(id));
    }
    let mut s = c.prepare_cached("SELECT id, name FROM accounts WHERE archived = 0")?;
    let accounts: Vec<(String, String)> =
        s.query_map([], |f| Ok((f.get(0)?, f.get(1)?)))?.collect::<Result<_, _>>()?;
    let mut equal = accounts.into_iter().filter(|(_, n)| Product::by_name(n) == Some(product));
    let first = equal.next();
    Ok(if equal.next().is_none() { first.map(|(id, _)| id) } else { None })
}

pub async fn preview(
    e: AppState,
    JsonBody(d): JsonBody<Readings>,
) -> ApiResult<Json<Vec<ReadingResult>>> {
    let now = e.clock.seconds();
    e.db.preview(move |c| Ok(Json(import(c, &d, now)?))).await
}

pub async fn confirm(
    e: AppState,
    JsonBody(d): JsonBody<Readings>,
) -> ApiResult<Json<Vec<ReadingResult>>> {
    backups::before(&e, "import").await?;
    let now = e.clock.seconds();
    e.db.write(move |c| Ok(Json(import(c, &d, now)?))).await
}

fn import(c: &Connection, d: &Readings, now: i64) -> ApiResult<Vec<ReadingResult>> {
    let log = Record::open(c, "reading", &d.file, now)?;
    Ok(application::import_readings(&log, d)?)
}

impl application::ReadingImport for Record<'_> {
    fn check_account(&self, account_id: &str) -> AppResult<()> {
        accounts::for_rules(&Sqlite(self.c), account_id)?;
        Ok(())
    }

    fn remember_product(&self, product: Product, account_id: &str) -> AppResult<()> {
        Ok(remember_product(self, product, account_id)?)
    }

    fn transaction(&self, id: &str) -> AppResult<Transaction> {
        transactions::find(&Sqlite(self.c), id)
    }

    fn save_cards(
        &self,
        account_id: &str,
        product: Product,
        cards: &[&CardStatement],
    ) -> AppResult<()> {
        Ok(cards::statements::save_imported(&Sqlite(self.c), &self.id, account_id, product, cards)?)
    }

    fn compare(&self, account_id: &str, to: Date, bank: i64) -> AppResult<Comparison> {
        Ok(Record::compare(self, account_id, to, bank)?)
    }
}

pub fn remember_product(r: &Record, product: Product, account_id: &str) -> ApiResult<()> {
    r.c.execute(
        "DELETE FROM imported WHERE source = 'reading' AND kind = 'product' AND key = ?1",
        [product.code()],
    )?;
    r.record("reading", "product", product.code(), account_id, Effect::Linked, None)
}

pub use keel_application::import::{ReadingResult, Readings, RowKeys, RowStatus, register};

impl RowRegistration for Record<'_> {
    fn imported(&self, key: &str) -> AppResult<Option<String>> {
        Ok(self.find("reading", "transaction", key)?)
    }

    fn matching(&self, account_id: &str, row: &Row) -> AppResult<Option<(String, bool)>> {
        Ok(matching(self.c, account_id, row)?)
    }

    fn opposite(&self, account_id: &str, row: &Row) -> AppResult<Option<(String, String)>> {
        Ok(opposite(self.c, account_id, row)?)
    }

    fn join(&self, id: &str, account_id: &str, row: &Row) -> AppResult<()> {
        Ok(join(self, id, account_id, row)?)
    }

    fn create(&self, account_id: &str, row: &Row) -> AppResult<String> {
        Ok(create(self, account_id, row)?)
    }

    fn confirm(
        &self,
        account_id: &str,
        key: &str,
        id: &str,
        effect: Effect,
        detail: Option<&str>,
    ) -> AppResult<()> {
        Sqlite(self.c).verify(id, account_id, true)?;
        Ok(self.record("reading", "transaction", key, id, effect, detail)?)
    }
}

/// A transaction with the same account and amount that no other row has claimed.
fn matching(c: &Connection, account_id: &str, f: &Row) -> ApiResult<Option<(String, bool)>> {
    let (from, to) = application::around(f.date)?;
    Ok(c.prepare_cached(
        "SELECT m.id, max(coalesce(p.date, m.date)) AS day, v.amount IS sum(p.amount)
         FROM transactions m
         JOIN entries p ON p.transaction_id = m.id AND p.account_id = ?1
         LEFT JOIN verified v ON v.transaction_id = m.id AND v.account_id = ?1
         WHERE m.deleted_at IS NULL AND m.kind <> 'opening'
           AND coalesce(p.date, m.date) BETWEEN ?2 AND ?3
           AND NOT EXISTS (SELECT 1 FROM imported i WHERE i.entity_id = m.id
                 AND i.source = 'reading' AND i.kind = 'transaction'
                 AND substr(i.key, 1, length(?1) + 1) = ?1 || '|')
         GROUP BY m.id HAVING sum(p.amount) = ?4
         ORDER BY abs(julianday(day) - julianday(?5)), m.id LIMIT 1",
    )?
    .query_row(params![account_id, from, to, f.amount, f.date.to_string()], |x| {
        Ok((x.get(0)?, x.get(2)?))
    })
    .optional()?)
}

/// The other half of a transfer: same value, opposite sign, another account and no category.
/// If there is more than one candidate, none is chosen.
fn opposite(c: &Connection, account_id: &str, f: &Row) -> ApiResult<Option<(String, String)>> {
    let (from, to) = application::around(f.date)?;
    let mut s = c.prepare_cached(
        "SELECT m.id, m.kind FROM transactions m
         JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
         JOIN accounts a ON a.id = p.account_id
         LEFT JOIN card_details d ON d.transaction_id = m.id
         WHERE m.deleted_at IS NULL
           AND (m.kind IN ('expense','income') OR (m.kind = 'adjustment' AND d.nature = 'payment'))
           AND coalesce(d.nature, 'payment') IN ('payment','advance')
           AND m.date BETWEEN ?2 AND ?3 AND p.amount = ?4 AND p.category_id IS NULL
           AND a.id <> ?1 AND a.currency = (SELECT currency FROM accounts WHERE id = ?1)
           AND (SELECT count(*) FROM entries x WHERE x.transaction_id = m.id AND x.role = 'main') = 1
         LIMIT 2",
    )?;
    let mut found: Vec<(String, String)> = s
        .query_map(params![account_id, from, to, -f.amount], |x| Ok((x.get(0)?, x.get(1)?)))?
        .collect::<Result<_, _>>()?;
    Ok(if found.len() == 1 { found.pop() } else { None })
}

/// Turns an expense or income into a transfer. The source entry goes first.
fn join(r: &Record, id: &str, account_id: &str, f: &Row) -> ApiResult<()> {
    let (entry, other, amount, date): (i64, String, i64, String) = r.c.query_row(
        "SELECT p.id, p.account_id, p.amount, m.date FROM entries p
         JOIN transactions m ON m.id = p.transaction_id
         WHERE m.id = ?1 AND p.role = 'main'",
        [id],
        |x| Ok((x.get(0)?, x.get(1)?, x.get(2)?, x.get(3)?)),
    )?;
    let new = (account_id, f.amount, f.date.to_string());
    let prior = (other.as_str(), amount, date);
    let (source, target) = application::transfer_sides(f.amount, new, prior);
    r.c.execute("DELETE FROM entries WHERE id = ?1", [entry])?;
    let mut s = r.c.prepare_cached(
        "INSERT INTO entries (transaction_id, account_id, amount, role, date)
         VALUES (?1, ?2, ?3, 'main', ?4)",
    )?;
    s.execute(params![id, source.0, source.1, None::<String>])?;
    s.execute(params![id, target.0, target.1, (target.2 != source.2).then_some(&target.2)])?;
    r.c.execute(
        "UPDATE transactions SET kind = 'transfer', date = ?2, version = version + 1,
                updated_at = ?3 WHERE id = ?1",
        params![id, source.2, r.now],
    )?;
    Ok(())
}

fn create(r: &Record, account_id: &str, f: &Row) -> ApiResult<String> {
    let id = Uuid::now_v7().to_string();
    let (kind, amount) = application::transaction_amount(f);
    let description: String = f.description.chars().take(200).collect();
    // The category last given to something with that same description.
    let category_id =
        r.c.prepare_cached(
            "SELECT p.category_id FROM transactions m
             JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
             JOIN categories k ON k.id = p.category_id AND k.archived = 0
             WHERE m.deleted_at IS NULL AND m.kind = ?1 AND m.description = ?2 COLLATE NOCASE
             ORDER BY m.date DESC, m.id DESC LIMIT 1",
        )?
        .query_row([kind.code(), &description], |x| x.get(0))
        .optional()?;
    let category_id = application::transaction_category(&Sqlite(r.c), category_id, f)?;
    let d = TransactionInput {
        category_id,
        description,
        ..TransactionInput::new(id.clone(), f.date, kind, account_id.into(), amount)
    };
    transactions::record(&Sqlite(r.c), &d, r.now)?;
    Ok(id)
}
