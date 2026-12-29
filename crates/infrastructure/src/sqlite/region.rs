use super::Sqlite;
use keel_application::error::{AppError, AppResult};
use keel_application::region::{Region, RegionReads, RegionWrites};

const KEY: &str = "region";

impl RegionReads for Sqlite<'_> {
    fn chosen_region(&self) -> AppResult<Option<Region>> {
        let text: Option<String> =
            self.one("SELECT value FROM settings WHERE key = ?1", [KEY], |f| f.get(0))?;
        text.map(|t| serde_json::from_str(&t).map_err(|e| AppError::Internal(e.to_string())))
            .transpose()
    }
}

impl RegionWrites for Sqlite<'_> {
    fn save_region(&self, region: &Region) -> AppResult<()> {
        let text = serde_json::to_string(region).map_err(|e| AppError::Internal(e.to_string()))?;
        self.run(
            "INSERT INTO settings (key, value) VALUES (?1, ?2)
             ON CONFLICT DO UPDATE SET value = excluded.value",
            [KEY, &text],
        )?;
        Ok(())
    }
}
