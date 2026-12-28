//! The plugins of the whole installation: which there are and who can speak of which bank. Only the
//! administrator changes them.

pub mod official;

use crate::error::{AppError, AppResult, ErrorCode};
use keel_domain::banks::{BankProduct, Banks, NoticeRules, ProductKind};
use keel_domain::money::Currency;
use keel_domain::plugins::{Manifest, PluginKind, Version};
use keel_domain::statements::Product;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// Where a plugin came from.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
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
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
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
#[ts(export)]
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
}

impl Plugin {
    pub fn of(m: &Manifest, source: PluginSource) -> Self {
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
        }
    }
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Plugins {
    pub installed: Vec<Plugin>,
    /// This person imported statements that no installed plugin can read any more.
    pub missing: bool,
}

/// What would be installed from a file.
#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct PluginPreview {
    pub plugin: Plugin,
    /// The version that would be replaced.
    pub replaces: Option<Version>,
}

/// `used` are the products this person has already imported statements of.
pub fn list(installed: &[Installed], used: &[Product]) -> Plugins {
    let banks = banks(installed);
    Plugins {
        installed: installed.iter().map(|p| Plugin::of(&p.manifest, p.source)).collect(),
        missing: used.iter().any(|code| banks.get(code).is_none()),
    }
}

/// Everything the installed plugins know about banks.
pub fn banks(installed: &[Installed]) -> Banks {
    Banks(installed.iter().flat_map(|p| p.manifest.products.clone()).collect())
}

/// A product is of a single plugin: otherwise nobody would know which of them read a statement.
fn check_free(installed: &[Installed], new: &Manifest) -> AppResult<()> {
    let others = installed.iter().filter(|p| p.manifest.id != new.id);
    let shares = |p: &&Installed| {
        p.manifest.products.iter().any(|a| new.products.iter().any(|b| a.code == b.code))
    };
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
        plugin: Plugin::of(&package.manifest, PluginSource::File),
        replaces: before.map(|p| p.manifest.version),
    })
}

pub fn install(
    s: &impl PluginWrites,
    package: &Package,
    source: PluginSource,
    now: i64,
) -> AppResult<Plugin> {
    check_free(&s.plugins()?, &package.manifest)?;
    s.save_plugin(package, source, now)?;
    Ok(Plugin::of(&package.manifest, source))
}

/// What was imported with it stays.
pub fn remove(s: &impl PluginWrites, id: &str) -> AppResult<()> {
    if s.delete_plugin(id)? { Ok(()) } else { Err(AppError::NotFound(ErrorCode::PluginNotFound)) }
}

#[cfg(test)]
mod tests;
