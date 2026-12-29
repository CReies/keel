//! The official list: what was reviewed and can be installed with one touch.

use super::{Installed, PluginSource, prices::new_sites};
use keel_domain::plugins::{FORMAT, Manifest, PluginKind, Version, is_id};
use keel_domain::statements::Product;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use ts_rs::TS;

/// `index.json`. Each one is read apart: an entry from a newer Keel does not hide the others.
#[derive(Debug, Deserialize)]
pub struct OfficialList {
    plugins: Vec<Value>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct Entry {
    /// Next to the list.
    pub file: String,
    pub sha256: String,
    #[serde(flatten)]
    pub manifest: Manifest,
}

impl Entry {
    fn is_usable(&self) -> bool {
        let name = self.file.strip_suffix(".keel").unwrap_or_default();
        // A name of a file and nothing else: it completes an address.
        let version = self.manifest.version.to_string();
        let plain = name == format!("{}-{version}", self.manifest.id);
        self.manifest.format <= FORMAT
            // Each person brings theirs. It would tell the others that there are.
            && self.manifest.kind != PluginKind::Companion
            && is_id(&self.manifest.id)
            && plain
            && self.manifest.check().is_ok()
    }
}

/// The ones this version of Keel can use.
pub fn entries(list: OfficialList) -> Vec<Entry> {
    let read = |v: Value| serde_json::from_value::<Entry>(v).ok();
    list.plugins.into_iter().filter_map(read).filter(Entry::is_usable).collect()
}

/// One of the official list, for whoever chooses.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct OfferedPlugin {
    pub id: String,
    pub kind: PluginKind,
    pub name: String,
    pub version: Version,
    pub author: String,
    pub description: String,
    /// The version there is, if it is installed.
    pub installed: Option<Version>,
    /// The one of the list is newer.
    pub update: bool,
    /// It reads statements like the ones this person already imported, and it is not installed.
    pub used: bool,
    /// It is given files to read.
    pub statements: bool,
    /// Every site it asks for prices.
    pub sites: Vec<String>,
    /// Keel does not ask these yet.
    pub new_sites: Vec<String>,
}

/// One installed from a file is of whoever made it: the list does not offer to change it.
pub fn offers(entries: &[Entry], installed: &[Installed], used: &[Product]) -> Vec<OfferedPlugin> {
    let mut offers: Vec<OfferedPlugin> = entries
        .iter()
        .map(|e| {
            let m = &e.manifest;
            let own = installed.iter().find(|p| p.manifest.id == m.id);
            let is_older = |p: &Installed| {
                p.source == PluginSource::Official && p.manifest.version < m.version
            };
            OfferedPlugin {
                id: m.id.clone(),
                kind: m.kind,
                name: m.name.clone(),
                version: m.version,
                author: m.author.clone(),
                description: m.description.clone(),
                installed: own.map(|p| p.manifest.version),
                update: own.is_some_and(is_older),
                used: own.is_none() && m.codes().any(|c| used.contains(c)),
                statements: m.codes().next().is_some(),
                sites: m.sites().to_vec(),
                new_sites: new_sites(own, m),
            }
        })
        .collect();
    offers.sort_by(|a, b| a.name.cmp(&b.name));
    offers
}
