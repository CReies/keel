//! Where a plugin asks for prices, whether it was accepted, and the key its site wants.

use super::{Installed, PluginReads, PluginWrites};
use crate::assistant::settings::KeyState;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::vault::Vault;
use keel_domain::plugins::Manifest;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct PluginPrices {
    /// The only ones that Keel asks for it.
    pub sites: Vec<String>,
    /// A code that works, to show how they are written.
    pub example: String,
    pub key: Option<PluginKey>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct PluginKey {
    /// How the site calls it.
    pub label: String,
    pub state: KeyState,
}

impl PluginPrices {
    pub fn of(m: &Manifest, state: KeyState) -> Option<Self> {
        let prices = m.prices.as_ref()?;
        let key = prices.key.as_ref().map(|k| PluginKey { label: k.label.clone(), state });
        Some(Self { sites: prices.sites.clone(), example: prices.example.clone(), key })
    }
}

/// An empty one deletes it.
#[derive(Deserialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct PluginKeyInput {
    pub key: String,
}

/// Those that Keel did not ask before.
pub fn new_sites(installed: Option<&Installed>, new: &Manifest) -> Vec<String> {
    let before = installed.map_or(&[][..], |p| p.manifest.sites());
    new.sites().iter().filter(|s| !before.contains(s)).cloned().collect()
}

/// Nobody finds out later that Keel asks one more site: whoever installs it has to have seen it.
pub(super) fn check_sites(new: &[String], accepted: &[String]) -> AppResult<()> {
    let sites: Vec<String> = new.iter().filter(|s| !accepted.contains(s)).cloned().collect();
    if sites.is_empty() {
        return Ok(());
    }
    Err(AppError::Conflict(ErrorCode::PluginNewSites { sites }))
}

/// What ties a key to its plugin once encrypted.
pub fn purpose(id: &str) -> String {
    format!("plugin:{id}")
}

pub fn key_state(p: &Installed, vault: &impl Vault) -> AppResult<KeyState> {
    let Some(sealed) = &p.key else { return Ok(KeyState::Missing) };
    let opened = vault.open(&purpose(&p.manifest.id), sealed)?;
    Ok(if opened.is_some() { KeyState::Saved } else { KeyState::Unreadable })
}

pub fn save_key(
    s: &impl PluginWrites,
    vault: &impl Vault,
    id: &str,
    d: &PluginKeyInput,
) -> AppResult<KeyState> {
    let installed = s.plugins()?.into_iter().find(|p| p.manifest.id == id);
    let plugin = installed.ok_or(AppError::NotFound(ErrorCode::PluginNotFound))?;
    if plugin.manifest.prices.is_none_or(|p| p.key.is_none()) {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }
    let key = d.key.trim();
    if key.is_empty() {
        s.save_plugin_key(id, None)?;
        return Ok(KeyState::Missing);
    }
    // It travels in an address or in a header.
    if key.len() > 500 || !key.bytes().all(|b| b.is_ascii_graphic()) {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }
    s.save_plugin_key(id, Some(&vault.seal(&purpose(id), key)?))?;
    Ok(KeyState::Saved)
}

/// Whether any of the installed ones can be asked for prices with that identifier.
pub fn has_prices(s: &impl PluginReads, id: &str) -> AppResult<bool> {
    Ok(s.plugins()?.iter().any(|p| p.manifest.id == id && p.manifest.prices.is_some()))
}
