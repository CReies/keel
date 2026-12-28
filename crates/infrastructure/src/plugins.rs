//! The plugins of this installation, ready to be asked.

pub mod check;
mod official;
pub mod package;
pub mod sandbox;

use crate::db::{Db, in_thread};
use crate::error::ApiResult;
use crate::import::statements::StatementText;
use crate::sqlite::Sqlite;
use keel_application::plugins::{self, Installed, PluginReads};
use keel_domain::banks::Banks;
use keel_domain::statements::Statement;
use keel_domain::statements::reading::ReadStatement;
use sandbox::Sandbox;

/// Where they are kept. The finances of each person do not know about them.
#[derive(Clone)]
pub struct Shelf {
    pub(crate) system: Db,
    /// Where the official list is. Empty if nobody wants it to be asked for.
    pub(crate) list: Option<String>,
}

/// What was read of each file, in the same order. Empty if nobody recognized it.
pub type Read = Vec<Option<Statement>>;

impl Shelf {
    pub async fn installed(&self) -> ApiResult<Vec<Installed>> {
        self.system.read(|c| Ok(Sqlite(c).plugins()?)).await
    }

    /// What the installed plugins know about banks.
    pub async fn banks(&self) -> ApiResult<Banks> {
        Ok(plugins::banks(&self.installed().await?))
    }

    /// Gives each file to the banks, one by one, until one of them recognizes it.
    pub async fn read(&self, texts: Vec<StatementText>) -> ApiResult<(Vec<StatementText>, Read)> {
        let readers = self.system.read(|c| Ok(Sqlite(c).readers()?)).await?;
        in_thread(move || {
            let mut read: Read = texts.iter().map(|_| None).collect();
            for (plugin, code) in &readers {
                read_with(plugin, code, &texts, &mut read);
            }
            Ok((texts, read))
        })
        .await
    }
}

fn read_with(plugin: &Installed, code: &[u8], texts: &[StatementText], read: &mut Read) {
    if read.iter().all(Option::is_some) {
        return;
    }
    let id = &plugin.manifest.id;
    let banks = Banks(plugin.manifest.products.clone());
    let sandbox = match Sandbox::open(code) {
        Ok(s) => s,
        Err(reason) => return tracing::warn!(plugin = %id, %reason, "a plugin does not open"),
    };
    for (text, place) in texts.iter().zip(read).filter(|(_, place)| place.is_none()) {
        match statement(&sandbox, &banks, &text.lines) {
            Ok(found) => *place = found,
            // Never what it read: only that it could not.
            Err(reason) => tracing::warn!(plugin = %id, %reason, "a plugin could not read a file"),
        }
    }
}

/// What a bank says of a text, checked. Empty if it does not recognize it.
pub fn statement(
    sandbox: &Sandbox,
    banks: &Banks,
    lines: &[String],
) -> Result<Option<Statement>, String> {
    let answer = sandbox.read_statement(lines)?;
    let read: Option<ReadStatement> = serde_json::from_slice(&answer)
        .map_err(|e| format!("the answer is not a statement: {e}"))?;
    read.map(|r| r.check(banks).map_err(|flaw| flaw.to_string())).transpose()
}
