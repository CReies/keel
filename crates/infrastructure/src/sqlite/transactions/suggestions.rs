use crate::sqlite::Sqlite;
use keel_application::error::AppResult;
use keel_application::transactions::{Suggestions, UsedDescription};
use keel_domain::transactions::TransactionKind;
use rusqlite::Row;

const ACCOUNT: &str =
    "SELECT p.account_id FROM entries p JOIN transactions m ON m.id = p.transaction_id
         JOIN accounts a ON a.id = p.account_id AND a.archived = 0
         WHERE m.deleted_at IS NULL AND m.kind = 'expense' AND m.date >= ?1
           AND NOT EXISTS (SELECT 1 FROM loans WHERE account_id = a.id)
         GROUP BY 1 ORDER BY count(*) DESC, max(m.created_at) DESC LIMIT 1";

const CATEGORIES: &str =
    "SELECT p.category_id FROM entries p JOIN transactions m ON m.id = p.transaction_id
         JOIN categories k ON k.id = p.category_id AND k.archived = 0 AND k.system = 0
         WHERE m.deleted_at IS NULL AND m.date >= ?1
         GROUP BY 1 ORDER BY count(*) DESC, max(m.created_at) DESC LIMIT 12";

/// With max(), SQLite takes the other columns from the most recent row.
const DESCRIPTIONS: &str =
    "SELECT m.description, m.kind, p.account_id, p.category_id, max(m.date || m.id)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
         WHERE m.deleted_at IS NULL AND m.description <> '' AND m.kind IN ('expense','income')
         GROUP BY m.search_text, m.kind ORDER BY 5 DESC LIMIT 200";

const TAGS: &str = "SELECT name FROM tags ORDER BY name LIMIT 200";

impl Sqlite<'_> {
    pub(super) fn used_since(&self, from: &str) -> AppResult<Suggestions> {
        Ok(Suggestions {
            account_id: self.one(ACCOUNT, [from], |f| f.get(0))?,
            categories: self.many(CATEGORIES, [from], |f| f.get(0))?,
            descriptions: self.many(DESCRIPTIONS, [], read_description)?,
            tags: self.many(TAGS, [], |f| f.get(0))?,
        })
    }
}

fn read_description(f: &Row) -> rusqlite::Result<UsedDescription> {
    let is_income = f.get_ref(1)?.as_str()? == "income";
    Ok(UsedDescription {
        description: f.get(0)?,
        kind: if is_income { TransactionKind::Income } else { TransactionKind::Expense },
        account_id: f.get(2)?,
        category_id: f.get(3)?,
    })
}
