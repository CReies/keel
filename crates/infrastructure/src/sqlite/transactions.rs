pub mod filter;
mod suggestions;

use super::Sqlite;
use crate::files;
use filter::{Bound, MATCHES};
use jiff::civil::Date;
use keel_application::error::{AppError, AppResult};
use keel_application::transactions::{
    EntryView, Sides, Suggestions, Transaction, TransactionFilter, TransactionInput,
    TransactionReads, TransactionWrites,
};
use keel_domain::text::normalize;
use keel_domain::transactions::{Entry, EntryRole, TransactionKind};
use rusqlite::{Row, params};

impl TransactionReads for Sqlite<'_> {
    fn transaction(&self, id: &str) -> AppResult<Option<Transaction>> {
        type Main = (String, String, String, String, i64, bool);
        let sql = "SELECT date, kind, description, note, version, assistant FROM transactions
             WHERE id = ?1 AND deleted_at IS NULL";
        let main: Option<Main> = self.one(sql, [id], |f| {
            Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?, f.get(4)?, f.get(5)?))
        })?;
        let Some((date, kind, description, note, version, assistant)) = main else {
            return Ok(None);
        };
        let entries = "SELECT p.account_id, p.amount, p.role, p.category_id, p.date,
                    v.amount IS sum(p.amount) OVER (PARTITION BY p.account_id)
             FROM entries p LEFT JOIN verified v
               ON v.transaction_id = p.transaction_id AND v.account_id = p.account_id
             WHERE p.transaction_id = ?1 ORDER BY p.id";
        let tags = "SELECT e.name FROM transaction_tags me JOIN tags e ON e.id = me.tag_id
             WHERE me.transaction_id = ?1 ORDER BY e.name";
        Ok(Some(Transaction {
            id: id.to_owned(),
            date,
            description,
            note,
            version,
            assistant,
            entries: self.many(entries, [id], read_entry)?,
            tags: self.many(tags, [id], |f| f.get(0))?,
            kind: TransactionKind::from_code(&kind)
                .ok_or_else(|| AppError::Internal(format!("unknown kind: {kind}")))?,
            card: self.card_detail(id)?,
            files: files::of(self.0, files::Owner::Transaction, id)?,
        }))
    }

    fn matching(
        &self,
        filter: &TransactionFilter,
        after: Option<(&str, &str)>,
        limit: usize,
    ) -> AppResult<Vec<(String, String)>> {
        let sql = format!(
            "SELECT m.date, m.id FROM transactions m
         WHERE {MATCHES} AND (:date_limit IS NULL OR (m.date, m.created_at, m.id) <
             (:date_limit, (SELECT created_at FROM transactions WHERE id = :id_limit), :id_limit))
         ORDER BY m.date DESC, m.created_at DESC, m.id DESC LIMIT :limit"
        );
        let (date, id) = after.unzip();
        let limit = i64::try_from(limit).unwrap_or(i64::MAX);
        let bound = Bound::new(filter);
        let mut params = bound.params();
        params.extend([
            (":date_limit", &date as _),
            (":id_limit", &id as _),
            (":limit", &limit as _),
        ]);
        self.many(&sql, params.as_slice(), |f| Ok((f.get(0)?, f.get(1)?)))
    }

    fn suggestions(&self, from: Date) -> AppResult<Suggestions> {
        self.used_since(&from.to_string())
    }

    fn sides(&self, id: &str) -> AppResult<Sides> {
        let sql = "SELECT count(DISTINCT a.currency), max(a.role = 'card')
             FROM entries p JOIN accounts a ON a.id = p.account_id WHERE p.transaction_id = ?1";
        let sides =
            self.one(sql, [id], |f| Ok(Sides { currencies: f.get(0)?, on_card: f.get(1)? }))?;
        Ok(sides.unwrap_or(Sides { currencies: 0, on_card: false }))
    }

    fn fingerprint_of(&self, id: &str) -> AppResult<Option<String>> {
        self.one("SELECT request_fingerprint FROM transactions WHERE id = ?1", [id], |f| f.get(0))
    }

    fn is_stored(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM transactions WHERE id = ?1", [id])
    }

    fn touches_archived(&self, id: &str) -> AppResult<bool> {
        let sql = "SELECT 1 FROM entries p JOIN accounts a ON a.id = p.account_id
                     WHERE p.transaction_id = ?1 AND a.archived = 1";
        self.exists(sql, [id])
    }
}

impl TransactionWrites for Sqlite<'_> {
    fn add_transaction(&self, d: &TransactionInput, fingerprint: &str, now: i64) -> AppResult<()> {
        let sql = "INSERT INTO transactions (id, date, kind, description, note, search_text, request_fingerprint, created_at, updated_at)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?8)";
        let (date, search) = (d.date.to_string(), search_text(d));
        let (description, note) = (d.description.trim(), d.note.trim());
        let row = params![d.id, date, d.kind.code(), description, note, search, fingerprint, now];
        self.run(sql, row)?;
        Ok(())
    }

    fn rewrite_transaction(&self, d: &TransactionInput, now: i64) -> AppResult<()> {
        let sql = "UPDATE transactions SET date = ?2, kind = ?3, description = ?4, note = ?5, search_text = ?6,
                version = version + 1, updated_at = ?7 WHERE id = ?1";
        let (date, search) = (d.date.to_string(), search_text(d));
        let (description, note) = (d.description.trim(), d.note.trim());
        self.run(sql, params![d.id, date, d.kind.code(), description, note, search, now])?;
        self.run("DELETE FROM entries WHERE transaction_id = ?1", [&d.id])?;
        self.run("DELETE FROM transaction_tags WHERE transaction_id = ?1", [&d.id])?;
        Ok(())
    }

    fn add_entry(&self, id: &str, p: &Entry, date: Option<Date>) -> AppResult<()> {
        let sql =
            "INSERT INTO entries (transaction_id, account_id, amount, role, category_id, date)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6)";
        let date = date.map(|f| f.to_string());
        self.run(sql, params![id, p.account_id, p.amount, p.role.code(), p.category_id, date])?;
        Ok(())
    }

    fn add_tag(&self, id: &str, name: &str) -> AppResult<()> {
        self.run("INSERT INTO tags (name) VALUES (?1) ON CONFLICT DO NOTHING", [name])?;
        let sql = "INSERT INTO transaction_tags SELECT ?1, id FROM tags WHERE name = ?2
             ON CONFLICT DO NOTHING";
        self.run(sql, [id, name])?;
        Ok(())
    }

    fn categorize(&self, id: &str, category: Option<&str>) -> AppResult<()> {
        let sql = "UPDATE entries SET category_id = ?2 WHERE transaction_id = ?1 AND role = 'main'";
        self.run(sql, params![id, category])?;
        Ok(())
    }

    fn move_to_date(&self, id: &str, date: Date) -> AppResult<()> {
        self.run("UPDATE transactions SET date = ?2 WHERE id = ?1", [id, &date.to_string()])?;
        Ok(())
    }

    fn verify(&self, id: &str, account: &str, verified: bool) -> AppResult<()> {
        let sql = if verified {
            "INSERT INTO verified (transaction_id, account_id, amount)
         SELECT transaction_id, account_id, sum(amount) FROM entries
         WHERE transaction_id = ?1 AND account_id = ?2 GROUP BY 1, 2
         ON CONFLICT DO UPDATE SET amount = excluded.amount"
        } else {
            "DELETE FROM verified WHERE transaction_id = ?1 AND account_id = ?2"
        };
        self.run(sql, [id, account])?;
        Ok(())
    }

    fn delete_transaction(&self, id: &str, now: i64) -> AppResult<()> {
        self.run("UPDATE transactions SET deleted_at = ?2 WHERE id = ?1", params![id, now])?;
        Ok(())
    }

    fn restore_transaction(&self, id: &str, now: i64) -> AppResult<bool> {
        let sql =
            "UPDATE transactions SET deleted_at = NULL, version = version + 1, updated_at = ?2
                     WHERE id = ?1 AND deleted_at IS NOT NULL";
        Ok(self.run(sql, params![id, now])? > 0)
    }

    fn touch_transaction(&self, id: &str, now: i64) -> AppResult<()> {
        let sql = "UPDATE transactions SET version = version + 1, updated_at = ?2 WHERE id = ?1";
        self.run(sql, params![id, now])?;
        Ok(())
    }
}

fn read_entry(f: &Row) -> rusqlite::Result<EntryView> {
    let is_gmf = f.get_ref(2)?.as_str()? == "gmf";
    Ok(EntryView {
        account_id: f.get(0)?,
        amount: f.get(1)?,
        role: if is_gmf { EntryRole::Gmf } else { EntryRole::Main },
        category_id: f.get(3)?,
        date: f.get(4)?,
        verified: f.get(5)?,
    })
}

fn search_text(d: &TransactionInput) -> String {
    normalize(&format!("{} {}", d.description.trim(), d.note.trim()))
}
