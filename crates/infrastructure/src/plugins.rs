//! The plugins of this installation, ready to be asked.

pub mod check;
pub mod companion;
mod official;
pub mod package;
mod prices;
pub mod sandbox;
mod sites;

use crate::config::PluginSites;
use crate::db::{Db, in_thread};
use crate::error::ApiResult;
use crate::import::statements::StatementText;
use crate::secrets::Secrets;
use crate::sqlite::Sqlite;
use keel_application::plugins::{self, Installed, PluginReads};
use keel_domain::banks::Banks;
use keel_domain::investments::platforms::Platforms;
use keel_domain::investments::statement::{InvestmentStatement, ReadInvestments};
use keel_domain::plugins::Manifest;
use keel_domain::statements::Statement;
use keel_domain::statements::reading::ReadStatement;
use sandbox::{PRICE_REQUEST, READ_INVESTMENTS, READ_PRICES, READ_STATEMENT, Sandbox};

/// Where they are kept. The finances of each person do not know about them.
#[derive(Clone)]
pub struct Shelf {
    pub(crate) system: Db,
    /// Where the official list is. Empty if nobody wants it to be asked for.
    pub(crate) list: Option<String>,
    pub(crate) sites: PluginSites,
    /// The one that encrypts the keys of the sites.
    pub(crate) secrets: Secrets,
}

pub enum Found {
    Bank(Statement),
    Platform(InvestmentStatement),
}

/// What was read of each file, in the same order. Empty if nobody recognized it.
pub type Read = Vec<Option<Found>>;

/// What the code of a plugin has to answer, by its card.
fn needs(m: &Manifest) -> Vec<&'static str> {
    let mut needs = vec![];
    if !m.products.is_empty() {
        needs.push(READ_STATEMENT);
    }
    if !m.platforms.is_empty() {
        needs.push(READ_INVESTMENTS);
    }
    if m.prices.is_some() {
        needs.extend([PRICE_REQUEST, READ_PRICES]);
    }
    needs
}

impl Shelf {
    pub async fn installed(&self) -> ApiResult<Vec<Installed>> {
        self.system.read(|c| Ok(Sqlite(c).plugins()?)).await
    }

    /// What the installed plugins know about banks.
    pub async fn banks(&self) -> ApiResult<Banks> {
        Ok(plugins::banks(&self.installed().await?))
    }

    /// And about where investments are kept.
    pub async fn platforms(&self) -> ApiResult<Platforms> {
        Ok(plugins::platforms(&self.installed().await?))
    }

    /// Gives each file to the plugins, one by one, until one of them recognizes it.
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
    let platforms = Platforms(plugin.manifest.platforms.clone());
    let sandbox = match Sandbox::open(code, &needs(&plugin.manifest)) {
        Ok(s) => s,
        Err(reason) => return tracing::warn!(plugin = %id, %reason, "a plugin does not open"),
    };
    for (text, place) in texts.iter().zip(read).filter(|(_, place)| place.is_none()) {
        let found = if banks.0.is_empty() {
            investments(&sandbox, &platforms, &text.lines).map(|s| s.map(Found::Platform))
        } else {
            statement(&sandbox, &banks, &text.lines).map(|s| s.map(Found::Bank))
        };
        match found {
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

/// The same, of a platform.
pub fn investments(
    sandbox: &Sandbox,
    platforms: &Platforms,
    lines: &[String],
) -> Result<Option<InvestmentStatement>, String> {
    let answer = sandbox.read_investments(lines)?;
    let read: Option<ReadInvestments> = serde_json::from_slice(&answer)
        .map_err(|e| format!("the answer is not a statement: {e}"))?;
    read.map(|r| r.check(platforms).map_err(|flaw| flaw.to_string())).transpose()
}
