use super::Sqlite;
use keel_application::error::AppResult;
use keel_application::language::{Language, LanguageReads, LanguageWrites};

const KEY: &str = "language";

impl LanguageReads for Sqlite<'_> {
    fn chosen_language(&self) -> AppResult<Option<Language>> {
        let code: Option<String> =
            self.one("SELECT value FROM settings WHERE key = ?1", [KEY], |f| f.get(0))?;
        Ok(code.and_then(|c| Language::of_tag(&c)))
    }
}

impl LanguageWrites for Sqlite<'_> {
    fn save_language(&self, language: Language) -> AppResult<()> {
        self.run(
            "INSERT INTO settings (key, value) VALUES (?1, ?2)
             ON CONFLICT DO UPDATE SET value = excluded.value",
            [KEY, language.code()],
        )?;
        Ok(())
    }
}
