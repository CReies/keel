//! The categories of a Cashew export. Its transactions are not read: the statements rule.

use super::columns::{cells, check_size};
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::http::JsonBody;
use crate::sqlite::Sqlite;
use axum::Json;
use jiff::civil::Date;
use keel_application::categories::{self, Category, CategoryKind, CategoryReads};
use keel_domain::text::normalize;
use rusqlite::Connection;
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use ts_rs::TS;

#[derive(Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct CategoryFile {
    text: String,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct FoundCategory {
    pub name: String,
    pub kind: CategoryKind,
    /// Whether Keel already has it, at any level.
    pub exists: bool,
    /// The one it is inside of today. It would have to leave it to have subcategories.
    pub inside: Option<String>,
    pub children: Vec<FoundChild>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct FoundChild {
    pub name: String,
    pub exists: bool,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct ChosenCategory {
    name: String,
    kind: CategoryKind,
    children: Vec<String>,
}

#[derive(Debug, Default, Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct SavedCategories {
    pub created: usize,
    /// The ones that became main ones.
    pub moved: Vec<String>,
}

/// A main one goes before a subcategory with the same name.
fn named<'a>(all: &'a [Category], name: &str, kind: CategoryKind) -> Option<&'a Category> {
    let n = normalize(name);
    let same = |x: &&Category| x.kind == kind && !x.system && normalize(&x.name) == n;
    all.iter().filter(same).min_by_key(|x| x.parent_id.is_some())
}

fn child<'a>(all: &'a [Category], parent: &Category, name: &str) -> Option<&'a Category> {
    let n = normalize(name);
    all.iter().find(|x| x.parent_id.as_ref() == Some(&parent.id) && normalize(&x.name) == n)
}

/// Each category with its subcategories and whether something was spent in it, by name.
type Tree = BTreeMap<String, (bool, BTreeMap<String, String>)>;

fn read(text: &str) -> ApiResult<Vec<(String, CategoryKind, Vec<String>)>> {
    let invalid = || ApiError::Invalid(ErrorCode::CsvColumnsNotFound);
    check_size(text)?;
    let rows = cells(text, ',')?;
    let (headers, rows) = rows.split_first().ok_or_else(invalid)?;
    let column = |name: &str| headers.iter().position(|h| h == name).ok_or_else(invalid);
    let (main, sub) = (column("category name")?, column("subcategory name")?);
    let income = column("income")?;
    let mut tree = Tree::new();
    let mut names = BTreeMap::new();
    for r in rows {
        let cell = |i: usize| r.get(i).map(String::as_str).unwrap_or_default();
        let name = cell(main);
        if name.is_empty() {
            continue;
        }
        let key = normalize(name);
        names.entry(key.clone()).or_insert_with(|| name.to_owned());
        let (spent, children) = tree.entry(key).or_default();
        // The column says it of each transaction: a refund does not make an income category.
        *spent |= cell(income) != "true";
        if !cell(sub).is_empty() {
            children.entry(normalize(cell(sub))).or_insert_with(|| cell(sub).to_owned());
        }
    }
    Ok(tree
        .into_iter()
        .filter_map(|(key, (spent, children))| {
            let kind = if spent { CategoryKind::Expense } else { CategoryKind::Income };
            Some((names.remove(&key)?, kind, children.into_values().collect()))
        })
        .collect())
}

pub async fn preview(
    e: AppState,
    JsonBody(d): JsonBody<CategoryFile>,
) -> ApiResult<Json<Vec<FoundCategory>>> {
    e.db.read(move |c| {
        let all = Sqlite(c).categories()?;
        let found = read(&d.text)?.into_iter().map(|(name, kind, children)| {
            let own = named(&all, &name, kind);
            let inside = own.and_then(|x| x.parent_id.as_ref());
            FoundCategory {
                exists: own.is_some(),
                inside: all.iter().find(|x| Some(&x.id) == inside).map(|x| x.name.clone()),
                children: children
                    .into_iter()
                    .map(|name| FoundChild {
                        exists: own.is_some_and(|p| child(&all, p, &name).is_some()),
                        name,
                    })
                    .collect(),
                name,
                kind,
            }
        });
        Ok(Json(found.collect()))
    })
    .await
}

/// Creates what is missing. Repeating it changes nothing.
pub async fn confirm(
    e: AppState,
    JsonBody(chosen): JsonBody<Vec<ChosenCategory>>,
) -> ApiResult<Json<SavedCategories>> {
    let today = e.clock.today();
    e.db.write(move |c| Ok(Json(save(c, chosen, today)?))).await
}

fn save(c: &Connection, chosen: Vec<ChosenCategory>, today: Date) -> ApiResult<SavedCategories> {
    let mut saved = SavedCategories::default();
    for d in chosen {
        let all = Sqlite(c).categories()?;
        let main = match named(&all, &d.name, d.kind) {
            Some(x) => {
                if x.parent_id.is_some() && !d.children.is_empty() {
                    categories::relocate(&Sqlite(c), &x.id, None, today)?;
                    saved.moved.push(x.name.clone());
                }
                x.id.clone()
            }
            None => {
                saved.created += 1;
                categories::add(&Sqlite(c), &d.name, d.kind, None)?.id
            }
        };
        if d.children.is_empty() {
            continue;
        }
        // Inside an archived one they could not be chosen.
        c.execute("UPDATE categories SET archived = 0 WHERE id = ?1", [&main])?;
        for name in d.children {
            let all = Sqlite(c).categories()?;
            let parent = all.iter().find(|x| x.id == main);
            if parent.is_none_or(|p| child(&all, p, &name).is_none()) {
                categories::add(&Sqlite(c), &name, d.kind, Some(&main))?;
                saved.created += 1;
            }
        }
    }
    Ok(saved)
}
