use super::Sqlite;
use keel_application::companions::{CompanionReads, CompanionWrites, KeptCompanion};
use keel_application::error::{AppError, AppResult};
use rusqlite::params;

impl CompanionReads for Sqlite<'_> {
    fn companions(&self) -> AppResult<Vec<KeptCompanion>> {
        let sql = "SELECT manifest, picture FROM companions ORDER BY added_at, id";
        let rows: Vec<(String, String)> = self.many(sql, [], |f| Ok((f.get(0)?, f.get(1)?)))?;
        let kept = |(manifest, picture): (String, String)| {
            let manifest =
                serde_json::from_str(&manifest).map_err(|e| AppError::Internal(e.to_string()))?;
            Ok(KeptCompanion { manifest, picture })
        };
        rows.into_iter().map(kept).collect()
    }
}

impl CompanionWrites for Sqlite<'_> {
    fn save_companion(&self, c: &KeptCompanion, now: i64) -> AppResult<()> {
        let manifest =
            serde_json::to_string(&c.manifest).map_err(|e| AppError::Internal(e.to_string()))?;
        // An update keeps its place among the others.
        self.run(
            "INSERT INTO companions (id, manifest, picture, added_at) VALUES (?1, ?2, ?3, ?4)
             ON CONFLICT DO UPDATE SET manifest = excluded.manifest, picture = excluded.picture",
            params![c.manifest.id, manifest, c.picture, now],
        )?;
        Ok(())
    }

    fn delete_companion(&self, id: &str) -> AppResult<bool> {
        Ok(self.run("DELETE FROM companions WHERE id = ?1", [id])? > 0)
    }
}
