//! What the imports know about the investments.

use super::Sqlite;
use keel_application::error::AppResult;
use keel_application::investments::assets::{AssetReads, AssetWrites, check_history};
use keel_application::investments::importing::Item;
use std::collections::BTreeSet;

impl Sqlite<'_> {
    pub fn forget_imported(&self, item: Item, key: &str) -> AppResult<()> {
        self.run(
            "DELETE FROM imported WHERE source = 'reading' AND kind = ?1 AND key = ?2",
            [item.code(), key],
        )?;
        Ok(())
    }

    pub fn is_operation_imported(&self, operation: &str) -> AppResult<bool> {
        let sql = "SELECT 1 FROM imported WHERE entity_id = ?1 AND kind = 'operation'";
        self.exists(sql, [operation])
    }

    /// Takes back operations and the assets that are left with nothing. Says how many.
    pub fn take_back_operations(
        &self,
        operations: &[&String],
        assets: &[&String],
    ) -> AppResult<usize> {
        let mut deleted = 0;
        let mut touched: BTreeSet<String> = BTreeSet::new();
        for id in operations {
            let sql = "SELECT asset_id FROM operations WHERE id = ?1";
            touched.extend(self.one::<String>(sql, [id], |f| f.get(0))?);
            deleted += self.run("DELETE FROM operations WHERE id = ?1", [id])?;
        }
        for asset in &touched {
            // A sale recorded by hand may need what was bought in here. Then nothing is undone.
            check_history(self, asset)?;
        }
        for id in assets {
            if !self.has_operations(id)? {
                self.remove_asset(id)?;
            }
        }
        // Another import may have recognized one that no longer exists: it must be able to bring it.
        self.run(
            "DELETE FROM imported WHERE kind = 'operation'
               AND NOT EXISTS (SELECT 1 FROM operations WHERE id = entity_id)",
            [],
        )?;
        Ok(deleted)
    }
}
