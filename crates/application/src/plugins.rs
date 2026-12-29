//! The plugins of the whole installation: which there are and who can speak of which bank. Only the
//! administrator changes them.

pub mod official;
pub mod prices;

use crate::assistant::settings::KeyState;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::vault::Vault;
use keel_domain::banks::{BankProduct, Banks, NoticeRules, ProductKind};
use keel_domain::investments::platforms::Platforms;
use keel_domain::money::Currency;
use keel_domain::plugins::{Manifest, PluginKind, Version};
use keel_domain::statements::Product;
use prices::{PluginPrices, check_sites, key_state, new_sites};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// Where a plugin came from.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "plugins/")]
pub enum PluginSource {
    /// Of the official list, where someone reviewed it.
    Official,
    File,
}

/// A plugin that can be installed: it was opened and it asks for nothing it cannot have.
#[derive(Debug, Clone)]
pub struct Package {
    pub manifest: Manifest,
    pub code: Vec<u8>,
    /// SHA-256 of the whole file.
    pub fingerprint: String,
}

#[derive(Debug, Clone)]
pub struct Installed {
    pub manifest: Manifest,
    pub source: PluginSource,
    /// The one of its site, encrypted.
    pub key: Option<String>,
}

pub trait PluginReads {
    /// By name.
    fn plugins(&self) -> AppResult<Vec<Installed>>;
}

pub trait PluginWrites: PluginReads {
    /// Takes the place of the one with the same identifier.
    fn save_plugin(&self, package: &Package, source: PluginSource, now: i64) -> AppResult<()>;
    /// Whether there was one.
    fn delete_plugin(&self, id: &str) -> AppResult<bool>;
    fn save_plugin_key(&self, id: &str, sealed: Option<&str>) -> AppResult<()>;
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct PluginProduct {
    pub code: Product,
    pub name: String,
    pub kind: ProductKind,
    pub currency: Currency,
}

impl From<&BankProduct> for PluginProduct {
    fn from(p: &BankProduct) -> Self {
        Self { code: p.code.clone(), name: p.name.clone(), kind: p.kind, currency: p.currency }
    }
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct Plugin {
    pub id: String,
    pub kind: PluginKind,
    pub name: String,
    pub version: Version,
    pub author: String,
    pub description: String,
    pub source: PluginSource,
    pub products: Vec<PluginProduct>,
    /// For the notifications of the app of the bank.
    pub notices: Vec<NoticeRules>,
    /// Names of the platforms whose statements it reads.
    pub platforms: Vec<String>,
    /// If it says how to ask for them.
    pub prices: Option<PluginPrices>,
}

impl Plugin {
    pub fn of(m: &Manifest, source: PluginSource, key: KeyState) -> Self {
        Self {
            id: m.id.clone(),
            kind: m.kind,
            name: m.name.clone(),
            version: m.version,
            author: m.author.clone(),
            description: m.description.clone(),
            source,
            products: m.products.iter().map(PluginProduct::from).collect(),
            notices: m.notices.clone(),
            platforms: m.platforms.iter().map(|p| p.name.clone()).collect(),
            prices: PluginPrices::of(m, key),
        }
    }
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct Plugins {
    pub installed: Vec<Plugin>,
    /// This person imported statements that no installed plugin can read any more.
    pub missing: bool,
}

/// What would be installed from a file.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct PluginPreview {
    pub plugin: Plugin,
    /// The version that would be replaced.
    pub replaces: Option<Version>,
    /// Keel does not ask these yet.
    pub new_sites: Vec<String>,
}

/// `used` are the products this person has already imported statements of.
pub fn list(installed: &[Installed], used: &[Product], vault: &impl Vault) -> AppResult<Plugins> {
    let read = |code: &Product| installed.iter().any(|p| p.manifest.codes().any(|c| c == code));
    let plugin = |p: &Installed| Ok(Plugin::of(&p.manifest, p.source, key_state(p, vault)?));
    Ok(Plugins {
        installed: installed.iter().map(plugin).collect::<AppResult<_>>()?,
        missing: !used.iter().all(read),
    })
}

pub fn find(s: &impl PluginReads, id: &str, vault: &impl Vault) -> AppResult<Plugin> {
    let found = s.plugins()?.into_iter().find(|p| p.manifest.id == id);
    let p = found.ok_or(AppError::NotFound(ErrorCode::PluginNotFound))?;
    Ok(Plugin::of(&p.manifest, p.source, key_state(&p, vault)?))
}

/// Everything the installed plugins know about banks.
pub fn banks(installed: &[Installed]) -> Banks {
    Banks(installed.iter().flat_map(|p| p.manifest.products.clone()).collect())
}

/// And about where investments are kept.
pub fn platforms(installed: &[Installed]) -> Platforms {
    Platforms(installed.iter().flat_map(|p| p.manifest.platforms.clone()).collect())
}

/// A product or a platform is of a single plugin: otherwise nobody would know which of them read a statement.
fn check_free(installed: &[Installed], new: &Manifest) -> AppResult<()> {
    let others = installed.iter().filter(|p| p.manifest.id != new.id);
    let shares = |p: &&Installed| p.manifest.codes().any(|a| new.codes().any(|b| a == b));
    others.clone().find(shares).map_or(Ok(()), |p| {
        let plugin = p.manifest.name.clone();
        Err(AppError::Conflict(ErrorCode::PluginProductTaken { plugin }))
    })
}

pub fn preview(s: &impl PluginReads, package: &Package) -> AppResult<PluginPreview> {
    let installed = s.plugins()?;
    check_free(&installed, &package.manifest)?;
    let before = installed.iter().find(|p| p.manifest.id == package.manifest.id);
    Ok(PluginPreview {
        plugin: Plugin::of(&package.manifest, PluginSource::File, KeyState::Missing),
        replaces: before.map(|p| p.manifest.version),
        new_sites: new_sites(before, &package.manifest),
    })
}

/// `sites` are the ones that whoever installs it saw and accepted.
pub fn install(
    s: &impl PluginWrites,
    package: &Package,
    source: PluginSource,
    sites: &[String],
    now: i64,
) -> AppResult<()> {
    let installed = s.plugins()?;
    check_free(&installed, &package.manifest)?;
    let id = &package.manifest.id;
    let new = new_sites(installed.iter().find(|p| p.manifest.id == *id), &package.manifest);
    check_sites(&new, sites)?;
    s.save_plugin(package, source, now)?;
    if new.is_empty() {
        return Ok(());
    }
    // The key was typed for the sites of before: it does not go to another one by itself.
    s.save_plugin_key(id, None)
}

/// What was imported with it stays.
pub fn remove(s: &impl PluginWrites, id: &str) -> AppResult<()> {
    if s.delete_plugin(id)? { Ok(()) } else { Err(AppError::NotFound(ErrorCode::PluginNotFound)) }
}

#[cfg(test)]
mod tests;
