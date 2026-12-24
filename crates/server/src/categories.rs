use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode, is_duplicate};
use crate::web::JsonBody;
use axum::{
    Json,
    extract::{Path, State},
};
use keel_core::transaction::TransactionKind;
use rusqlite::{Connection, OptionalExtension, Row, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;
use uuid::Uuid;

/// Category that receives the 4x1000 tax. The initial migration creates it.
pub const GMF: &str = "gmf";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum CategoryKind {
    Income,
    Expense,
}

impl CategoryKind {
    fn code(self) -> &'static str {
        match self {
            Self::Income => "income",
            Self::Expense => "expense",
        }
    }
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Category {
    pub id: String,
    pub name: String,
    pub kind: CategoryKind,
    pub parent_id: Option<String>,
    pub archived: bool,
    /// System categories cannot be edited.
    pub system: bool,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct NewCategory {
    name: String,
    kind: CategoryKind,
    parent_id: Option<String>,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct CategoryEdit {
    name: String,
    archived: bool,
}

const COLUMNS: &str = "id, name, kind, parent_id, archived, system";

pub fn list_all(c: &Connection) -> ApiResult<Vec<Category>> {
    let mut s = c.prepare_cached(&format!(
        "SELECT {COLUMNS} FROM categories ORDER BY kind, position, name"
    ))?;
    Ok(s.query_map([], read_row)?.collect::<Result<_, _>>()?)
}

fn read_row(f: &Row) -> rusqlite::Result<Category> {
    Ok(Category {
        id: f.get(0)?,
        name: f.get(1)?,
        kind: if f.get_ref(2)?.as_str()? == "income" {
            CategoryKind::Income
        } else {
            CategoryKind::Expense
        },
        parent_id: f.get(3)?,
        archived: f.get(4)?,
        system: f.get(5)?,
    })
}

fn find(c: &Connection, id: &str) -> ApiResult<Category> {
    c.query_row(&format!("SELECT {COLUMNS} FROM categories WHERE id = ?1"), [id], read_row)
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::CategoryNotFound))
}

/// Creates a category and returns its identifier.
pub fn insert(
    c: &Connection,
    name: &str,
    kind: CategoryKind,
    parent_id: Option<&str>,
) -> ApiResult<String> {
    let id = Uuid::now_v7().to_string();
    save_unique(c.execute(
        "INSERT INTO categories (id, name, kind, parent_id, position) VALUES (?1, ?2, ?3, ?4, 50)",
        params![id, check_name(name)?, kind.code(), parent_id],
    ))?;
    Ok(id)
}

/// Only income and expenses carry a category, and it must be of the same kind.
pub fn validate(c: &Connection, id: &str, kind: TransactionKind) -> ApiResult<()> {
    let category = find(c, id)?;
    match (kind, category.kind) {
        (TransactionKind::Expense, CategoryKind::Expense)
        | (TransactionKind::Income, CategoryKind::Income) => Ok(()),
        (TransactionKind::Expense | TransactionKind::Income, _) => {
            Err(ApiError::Invalid(ErrorCode::CategoryMismatch { category: category.name, kind }))
        }
        _ => Err(ApiError::Invalid(ErrorCode::CategoryNotAllowed)),
    }
}

fn check_name(name: &str) -> ApiResult<String> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > 60 {
        return Err(ApiError::Invalid(ErrorCode::NameLength));
    }
    Ok(name.to_owned())
}

fn save_unique(r: rusqlite::Result<usize>) -> ApiResult<()> {
    match r {
        Ok(_) => Ok(()),
        Err(e) if is_duplicate(&e) => Err(ApiError::Conflict(ErrorCode::CategoryNameTaken)),
        Err(e) => Err(e.into()),
    }
}

pub async fn list(State(e): State<AppState>) -> ApiResult<Json<Vec<Category>>> {
    e.db.read(|c| Ok(Json(list_all(c)?))).await
}

pub async fn create(
    State(e): State<AppState>,
    JsonBody(d): JsonBody<NewCategory>,
) -> ApiResult<Json<Category>> {
    e.db.write(move |c| {
        if let Some(parent) = &d.parent_id {
            let parent = find(c, parent)?;
            if parent.kind != d.kind || parent.parent_id.is_some() {
                return Err(ApiError::Invalid(ErrorCode::InvalidParentCategory));
            }
        }
        let id = insert(c, &d.name, d.kind, d.parent_id.as_deref())?;
        Ok(Json(find(c, &id)?))
    })
    .await
}

pub async fn edit(
    State(e): State<AppState>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CategoryEdit>,
) -> ApiResult<Json<Category>> {
    let name = check_name(&d.name)?;
    e.db.write(move |c| {
        if find(c, &id)?.system {
            return Err(ApiError::Invalid(ErrorCode::SystemCategory));
        }
        save_unique(c.execute(
            "UPDATE categories SET name = ?2, archived = ?3 WHERE id = ?1",
            params![id, name, d.archived],
        ))?;
        Ok(Json(find(c, &id)?))
    })
    .await
}
