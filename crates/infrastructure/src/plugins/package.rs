//! The file of a plugin: a ZIP with its card and its code.

use super::companion::PICTURE;
use super::needs;
use super::sandbox::{Refused, Sandbox};
use keel_application::error::{AppError, ErrorCode};
use keel_application::plugins::Package;
use keel_domain::plugins::{FORMAT, Manifest, PluginKind};
use serde::Deserialize;
use sha2::{Digest, Sha256};
use std::io::{Cursor, Read};
use thiserror::Error;
use zip::ZipArchive;

pub const MAX_SIZE: usize = 8 * 1024 * 1024;
const MAX_MANIFEST: u64 = 256 * 1024;

pub const MANIFEST: &str = "plugin.json";
pub const CODE: &str = "plugin.wasm";

/// Why it cannot be installed. Whoever makes the plugin sees it whole.
#[derive(Debug, Error)]
pub enum Broken {
    #[error("the file is larger than 8 MB")]
    TooLarge,
    #[error("it is not a plugin file: {0}")]
    NotAPlugin(String),
    #[error("it was made for a newer Keel: its format is {0} and this one reads up to {FORMAT}")]
    NeedsUpdate(u32),
    #[error("{MANIFEST}: {0}")]
    Manifest(String),
    #[error("{CODE}: {0}")]
    Code(Refused),
    #[error("{PICTURE}: {0}")]
    Picture(String),
    #[error("it is not a companion")]
    NotACompanion,
    #[error("it is a companion, and it reads nothing")]
    ReadsNothing,
}

impl From<Broken> for AppError {
    fn from(b: Broken) -> Self {
        tracing::debug!(reason = %b, "a plugin file was rejected");
        Self::Invalid(match b {
            Broken::TooLarge => ErrorCode::FileTooLarge,
            Broken::NeedsUpdate(_) => ErrorCode::PluginNeedsUpdate,
            Broken::Code(Refused::AsksFor(_)) => ErrorCode::PluginAsksForMore,
            Broken::NotACompanion => ErrorCode::CompanionExpected,
            Broken::ReadsNothing => ErrorCode::PluginReadsNothing,
            _ => ErrorCode::PluginDamaged,
        })
    }
}

/// The only thing that is read before knowing whether the rest is understood.
#[derive(Deserialize)]
struct Format {
    format: u32,
}

pub fn open(file: &[u8]) -> Result<Package, Broken> {
    if file.len() > MAX_SIZE {
        return Err(Broken::TooLarge);
    }
    let mut zip = unzip(file)?;
    let manifest = card(&mut zip)?;
    if manifest.kind == PluginKind::Companion {
        return Err(Broken::ReadsNothing);
    }
    let code = part(&mut zip, CODE, MAX_SIZE as u64)?;
    Sandbox::open(&code, &needs(&manifest)).map_err(Broken::Code)?;
    Ok(Package { manifest, code, fingerprint: fingerprint(file) })
}

type Zip<'a> = ZipArchive<Cursor<&'a [u8]>>;

pub(super) fn unzip(file: &[u8]) -> Result<Zip<'_>, Broken> {
    ZipArchive::new(Cursor::new(file)).map_err(|e| Broken::NotAPlugin(e.to_string()))
}

pub(super) fn card(zip: &mut Zip) -> Result<Manifest, Broken> {
    let manifest = part(zip, MANIFEST, MAX_MANIFEST)?;
    let read = |e: serde_json::Error| Broken::Manifest(e.to_string());
    let Format { format } = serde_json::from_slice(&manifest).map_err(read)?;
    if format > FORMAT {
        return Err(Broken::NeedsUpdate(format));
    }
    let manifest: Manifest = serde_json::from_slice(&manifest).map_err(read)?;
    manifest.check().map_err(Broken::Manifest)?;
    Ok(manifest)
}

pub fn fingerprint(file: &[u8]) -> String {
    hex::encode(Sha256::digest(file))
}

pub(super) fn part(zip: &mut Zip, name: &str, max: u64) -> Result<Vec<u8>, Broken> {
    let missing = |e: zip::result::ZipError| Broken::NotAPlugin(format!("{name}: {e}"));
    let entry = zip.by_name(name).map_err(missing)?;
    let mut bytes = vec![];
    // What it says to measure is not believed: only so much is unpacked.
    let read = entry.take(max + 1).read_to_end(&mut bytes);
    read.map_err(|e| Broken::NotAPlugin(format!("{name}: {e}")))?;
    if bytes.len() as u64 > max { Err(Broken::TooLarge) } else { Ok(bytes) }
}
