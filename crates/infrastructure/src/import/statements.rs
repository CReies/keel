//! The statements of the banks: what the plugins read of them and the account of each one.

use super::entity;
use super::platforms::{PlatformStatements, suggest};
use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use crate::plugins::Found;
use axum::Json;
use jiff::civil::Date;
use keel_domain::banks::{Banks, ProductKind};
use keel_domain::investments::statement::InvestmentStatement;
use keel_domain::money::Currency;
use keel_domain::statements::{self, Product, Statement};
use rusqlite::Connection;
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use ts_rs::TS;

#[derive(Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct StatementText {
    pub file: String,
    pub lines: Vec<String>,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct ParsedStatements {
    pub products: Vec<ProductStatements>,
    pub platforms: Vec<PlatformStatements>,
    /// Files that are not a known statement.
    pub unread: Vec<String>,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct ProductStatements {
    pub product: Product,
    pub name: String,
    pub kind: ProductKind,
    pub currency: Currency,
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
    let (banks, platforms) = (e.shelf.banks().await?, e.shelf.platforms().await?);
    let (texts, read) = e.shelf.read(texts).await?;
    let today = e.clock.today();
    e.db.read(move |c| {
        let mut unread = vec![];
        let mut groups: BTreeMap<Product, Vec<Statement>> = BTreeMap::new();
        let mut invested: BTreeMap<Product, Vec<InvestmentStatement>> = BTreeMap::new();
        for (t, found) in texts.into_iter().zip(read) {
            match found {
                Some(Found::Bank(x)) => groups.entry(x.product.clone()).or_default().push(x),
                Some(Found::Platform(x)) => {
                    invested.entry(x.platform.clone()).or_default().push(x);
                }
                None => unread.push(t.file),
            }
        }
        let products = groups
            .into_iter()
            .filter_map(|(product, list)| Some((banks.get(&product)?, list)))
            .map(|(product, list)| {
                let total = list.len();
                let statements = statements::sort(list);
                Ok(ProductStatements {
                    product: product.code.clone(),
                    name: product.name.clone(),
                    kind: product.kind,
                    currency: product.currency,
                    account_id: account_for(c, &banks, &product.code)?,
                    duplicates: total - statements.len(),
                    gaps: statements::gaps(&statements),
                    statements,
                })
            })
            .collect::<ApiResult<_>>()?;
        let platforms = invested
            .into_iter()
            .filter_map(|(code, list)| Some((platforms.get(&code)?, list)))
            .map(|(platform, list)| suggest(c, platform, list, today))
            .collect::<ApiResult<_>>()?;
        Ok(Json(ParsedStatements { products, platforms, unread }))
    })
    .await
}

/// The account used last time or, failing that, the one named after the product.
pub fn account_for(c: &Connection, banks: &Banks, product: &Product) -> ApiResult<Option<String>> {
    if let Some(id) = entity(c, "reading", "product", product.code())? {
        return Ok(Some(id));
    }
    let mut s = c.prepare_cached("SELECT id, name FROM accounts WHERE archived = 0")?;
    let accounts: Vec<(String, String)> =
        s.query_map([], |f| Ok((f.get(0)?, f.get(1)?)))?.collect::<Result<_, _>>()?;
    let mut equal =
        accounts.into_iter().filter(|(_, n)| banks.by_name(n).is_some_and(|p| p.code == *product));
    let first = equal.next();
    Ok(if equal.next().is_none() { first.map(|(id, _)| id) } else { None })
}
