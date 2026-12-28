//! The plugins, in the database of the installation.

use super::Sqlite;
use keel_application::error::{AppError, AppResult};
use keel_application::plugins::{Installed, Package, PluginReads, PluginSource, PluginWrites};
use keel_domain::plugins::PluginKind;
use keel_domain::statements::Product;
use rusqlite::params;

fn code(source: PluginSource) -> &'static str {
    match source {
        PluginSource::Official => "official",
        PluginSource::File => "file",
    }
}

impl PluginReads for Sqlite<'_> {
    fn plugins(&self) -> AppResult<Vec<Installed>> {
        let sql = "SELECT manifest, source FROM plugins ORDER BY id";
        let rows: Vec<(String, String)> = self.many(sql, [], |f| Ok((f.get(0)?, f.get(1)?)))?;
        let mut plugins = rows
            .into_iter()
            .map(|(manifest, source)| {
                let manifest = serde_json::from_str(&manifest)
                    .map_err(|e| AppError::Internal(e.to_string()))?;
                let official = source == code(PluginSource::Official);
                let source = if official { PluginSource::Official } else { PluginSource::File };
                Ok(Installed { manifest, source })
            })
            .collect::<AppResult<Vec<_>>>()?;
        plugins.sort_by_key(|p| p.manifest.name.to_lowercase());
        Ok(plugins)
    }
}

impl PluginWrites for Sqlite<'_> {
    fn save_plugin(&self, p: &Package, source: PluginSource, now: i64) -> AppResult<()> {
        let manifest =
            serde_json::to_string(&p.manifest).map_err(|e| AppError::Internal(e.to_string()))?;
        self.run(
            "INSERT INTO plugins (id, manifest, code, fingerprint, source, installed_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)
             ON CONFLICT DO UPDATE SET manifest = excluded.manifest, code = excluded.code,
               fingerprint = excluded.fingerprint, source = excluded.source,
               installed_at = excluded.installed_at",
            params![p.manifest.id, manifest, p.code, p.fingerprint, code(source), now],
        )?;
        Ok(())
    }

    fn delete_plugin(&self, id: &str) -> AppResult<bool> {
        Ok(self.run("DELETE FROM plugins WHERE id = ?1", [id])? > 0)
    }
}

impl Sqlite<'_> {
    /// Those that read statements, with what they run.
    pub fn readers(&self) -> AppResult<Vec<(Installed, Vec<u8>)>> {
        let banks = self.plugins()?.into_iter().filter(|p| p.manifest.kind == PluginKind::Bank);
        let sql = "SELECT code FROM plugins WHERE id = ?1";
        let code = |p: &Installed| self.one(sql, [&p.manifest.id], |f| f.get(0));
        banks
            .map(|p| {
                let code = code(&p)?.unwrap_or_default();
                Ok((p, code))
            })
            .collect()
    }

    /// The products this person imported statements of. Not of the installation: of its finances.
    pub fn used_products(&self) -> AppResult<Vec<Product>> {
        let sql = "SELECT key FROM imported WHERE source = 'reading' AND kind = 'product'";
        let codes: Vec<String> = self.many(sql, [], |f| f.get(0))?;
        Ok(codes.iter().filter_map(|c| Product::parse(c)).collect())
    }
}
