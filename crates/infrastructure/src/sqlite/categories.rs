use super::Sqlite;
use keel_application::categories::{Category, CategoryKind, CategoryReads, CategoryWrites};
use keel_application::error::{AppResult, ErrorCode};
use rusqlite::{Row, params};

const TAKEN: ErrorCode = ErrorCode::CategoryNameTaken;

impl CategoryReads for Sqlite<'_> {
    fn categories(&self) -> AppResult<Vec<Category>> {
        let sql = "SELECT id, name, kind, parent_id, archived, system FROM categories
                   ORDER BY kind, position, name";
        self.many(sql, [], read_row)
    }

    fn category(&self, id: &str) -> AppResult<Option<Category>> {
        let sql =
            "SELECT id, name, kind, parent_id, archived, system FROM categories WHERE id = ?1";
        self.one(sql, [id], read_row)
    }

    fn has_subcategories(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM categories WHERE parent_id = ?1", [id])
    }

    fn is_used(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM entries WHERE category_id = ?1", [id])
    }
}

impl CategoryWrites for Sqlite<'_> {
    fn add_category(&self, c: &Category) -> AppResult<()> {
        let sql = "INSERT INTO categories (id, name, kind, parent_id, archived, system, position)
                   VALUES (?1, ?2, ?3, ?4, ?5, ?6, 50)";
        let kind = match c.kind {
            CategoryKind::Income => "income",
            CategoryKind::Expense => "expense",
        };
        self.run_unique(sql, params![c.id, c.name, kind, c.parent_id, c.archived, c.system], TAKEN)
    }

    fn edit_category(&self, id: &str, name: &str, archived: bool) -> AppResult<()> {
        let sql = "UPDATE categories SET name = ?2, archived = ?3 WHERE id = ?1";
        self.run_unique(sql, params![id, name, archived], TAKEN)
    }

    fn move_category(&self, id: &str, parent: Option<&str>) -> AppResult<()> {
        let sql = "UPDATE categories SET parent_id = ?2 WHERE id = ?1";
        self.run_unique(sql, params![id, parent], TAKEN)
    }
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
