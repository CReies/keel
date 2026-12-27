use super::Sqlite;
use keel_application::error::{AppError, AppResult};
use keel_application::look::{LookReads, LookWrites, Pieces};

const KEY: &str = "look";

impl LookReads for Sqlite<'_> {
    fn pieces(&self) -> AppResult<Pieces> {
        let text: Option<String> =
            self.one("SELECT value FROM settings WHERE key = ?1", [KEY], |f| f.get(0))?;
        text.map_or_else(
            || Ok(Pieces::new()),
            |t| serde_json::from_str(&t).map_err(|e| AppError::Internal(e.to_string())),
        )
    }
}

impl LookWrites for Sqlite<'_> {
    fn save_pieces(&self, pieces: &Pieces) -> AppResult<()> {
        let text = serde_json::to_string(pieces).map_err(|e| AppError::Internal(e.to_string()))?;
        self.run(
            "INSERT INTO settings (key, value) VALUES (?1, ?2)
             ON CONFLICT DO UPDATE SET value = excluded.value",
            [KEY, &text],
        )?;
        Ok(())
    }
}
