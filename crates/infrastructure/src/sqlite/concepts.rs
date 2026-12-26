use super::Sqlite;
use keel_application::concepts::{Concept, ConceptReads, ConceptWrites, Memory, Product};
use keel_application::error::AppResult;
use keel_domain::transactions::TransactionKind;
use rusqlite::params;

impl ConceptReads for Sqlite<'_> {
    fn memory(&self) -> AppResult<Memory> {
        let concepts=self.many("SELECT place, kind, description, category_id, automatic FROM concepts ORDER BY place, kind", [], |f| {
            Ok(Concept {
                place: f.get(0)?,
                kind: TransactionKind::from_code(f.get_ref(1)?.as_str()?).ok_or(rusqlite::Error::InvalidQuery)?,
                description: f.get(2)?,
                category_id: f.get(3)?,
                automatic: f.get(4)?,
            })
        })?;
        let products =
            self.many("SELECT name, account_id FROM bank_products ORDER BY name", [], |f| {
                Ok(Product { name: f.get(0)?, account_id: f.get(1)? })
            })?;
        Ok(Memory { concepts, products })
    }
}

impl ConceptWrites for Sqlite<'_> {
    fn forget(&self, place: &str, kind: TransactionKind) -> AppResult<()> {
        self.run("DELETE FROM concepts WHERE place = ?1 AND kind = ?2", [place, kind.code()])?;
        Ok(())
    }
    fn remember(&self, place: &str, k: &Concept, category: Option<&str>) -> AppResult<()> {
        self.run(
            "INSERT INTO concepts (place, kind, description, category_id, automatic)
             VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT DO UPDATE SET description = excluded.description,
               category_id = excluded.category_id, automatic = excluded.automatic",
            params![place, k.kind.code(), k.description.trim(), category, k.automatic],
        )?;
        Ok(())
    }
    fn match_product(&self, name: &str, account: &str) -> AppResult<()> {
        self.run(
            "INSERT INTO bank_products (name, account_id)
             SELECT ?1, id FROM accounts WHERE id = ?2
             ON CONFLICT DO UPDATE SET account_id = excluded.account_id",
            [name, account],
        )?;
        Ok(())
    }
}
