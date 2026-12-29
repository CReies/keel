//! What the money is spent on or comes from, in two levels.

use crate::budgets::{self, BudgetReads};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_name;
use crate::region::RegionReads;
use jiff::civil::Date;
use keel_domain::transactions::TransactionKind;
use serde::{Deserialize, Serialize};
use ts_rs::TS;
use uuid::Uuid;

#[cfg(test)]
mod tests;

/// Category that receives the tax on transactions, the 4x1000 in Colombia. The initial migration
/// creates it.
pub const GMF: &str = "gmf";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "categories/")]
pub enum CategoryKind {
    Income,
    Expense,
}

#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "categories/")]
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
#[ts(export, export_to = "categories/")]
pub struct NewCategory {
    name: String,
    kind: CategoryKind,
    parent_id: Option<String>,
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "categories/")]
pub struct CategoryEdit {
    name: String,
    archived: bool,
    /// Without it, the category stays where it is.
    #[ts(optional)]
    place: Option<CategoryPlace>,
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "categories/")]
pub struct CategoryPlace {
    /// Empty: it is a main one.
    parent_id: Option<String>,
}

pub trait CategoryReads {
    fn categories(&self) -> AppResult<Vec<Category>>;
    fn category(&self, id: &str) -> AppResult<Option<Category>>;
    fn has_subcategories(&self, id: &str) -> AppResult<bool>;
    fn is_used(&self, id: &str) -> AppResult<bool>;
}

/// Each one fails with [`ErrorCode::CategoryNameTaken`] if there is another with that name there.
pub trait CategoryWrites {
    fn add_category(&self, category: &Category) -> AppResult<()>;
    fn edit_category(&self, id: &str, name: &str, archived: bool) -> AppResult<()>;
    fn move_category(&self, id: &str, parent: Option<&str>) -> AppResult<()>;
}

/// The one of the tax is not shown where there is no tax, unless something was charged before.
pub fn list(s: &(impl CategoryReads + RegionReads + ?Sized)) -> AppResult<Vec<Category>> {
    let mut all = s.categories()?;
    if s.region()?.tax.is_none() && !s.is_used(GMF)? {
        all.retain(|c| c.id != GMF);
    }
    Ok(all)
}

pub fn create(
    s: &(impl CategoryReads + CategoryWrites + ?Sized),
    d: &NewCategory,
) -> AppResult<Category> {
    if let Some(parent) = &d.parent_id {
        check_parent(s, parent, d.kind)?;
    }
    add(s, &d.name, d.kind, d.parent_id.as_deref())
}

pub fn edit(
    s: &(impl CategoryReads + CategoryWrites + BudgetReads + ?Sized),
    id: &str,
    d: &CategoryEdit,
    today: Date,
) -> AppResult<Category> {
    let name = check_name(&d.name)?;
    if find(s, id)?.system {
        return Err(AppError::Invalid(ErrorCode::SystemCategory));
    }
    s.edit_category(id, &name, d.archived)?;
    if let Some(place) = &d.place {
        relocate(s, id, place.parent_id.as_deref(), today)?;
    }
    find(s, id)
}

/// Adds one to a parent already checked, or to the main ones.
pub fn add(
    s: &(impl CategoryWrites + ?Sized),
    name: &str,
    kind: CategoryKind,
    parent: Option<&str>,
) -> AppResult<Category> {
    let category = Category {
        id: Uuid::now_v7().to_string(),
        name: check_name(name)?,
        kind,
        parent_id: parent.map(str::to_owned),
        archived: false,
        system: false,
    };
    s.add_category(&category)?;
    Ok(category)
}

/// Puts a category inside another one, or among the main ones. Its transactions stay as they are.
pub fn relocate(
    s: &(impl CategoryReads + CategoryWrites + BudgetReads + ?Sized),
    id: &str,
    parent: Option<&str>,
    today: Date,
) -> AppResult<()> {
    let category = find(s, id)?;
    if category.parent_id.as_deref() == parent {
        return Ok(());
    }
    if category.system {
        return Err(AppError::Invalid(ErrorCode::SystemCategory));
    }
    if let Some(parent) = parent {
        if parent == id || s.has_subcategories(id)? {
            return Err(AppError::Invalid(ErrorCode::CategoryHasChildren));
        }
        check_parent(s, parent, category.kind)?;
    }
    s.move_category(id, parent)?;
    // The budgets of the months that ended are left as they were.
    budgets::check_fit(s, today.first_of_month())
}

/// Only income and expenses carry a category, and it must be of the same kind.
pub fn validate(
    s: &(impl CategoryReads + ?Sized),
    id: &str,
    kind: TransactionKind,
) -> AppResult<()> {
    let category = find(s, id)?;
    match (kind, category.kind) {
        (TransactionKind::Expense, CategoryKind::Expense)
        | (TransactionKind::Income, CategoryKind::Income) => Ok(()),
        (TransactionKind::Expense | TransactionKind::Income, _) => {
            Err(AppError::Invalid(ErrorCode::CategoryMismatch { category: category.name, kind }))
        }
        _ => Err(AppError::Invalid(ErrorCode::CategoryNotAllowed)),
    }
}

fn find(s: &(impl CategoryReads + ?Sized), id: &str) -> AppResult<Category> {
    s.category(id)?.ok_or(AppError::NotFound(ErrorCode::CategoryNotFound))
}

/// There are two levels: whatever has subcategories cannot be inside another one.
fn check_parent(
    s: &(impl CategoryReads + ?Sized),
    parent: &str,
    kind: CategoryKind,
) -> AppResult<()> {
    let parent = find(s, parent)?;
    if parent.kind != kind || parent.parent_id.is_some() {
        return Err(AppError::Invalid(ErrorCode::InvalidParentCategory));
    }
    Ok(())
}
