//! The files in a folder of the device, as an app has them.

use crate::{Done, files::BEFORE, files::Files, wrong};
use keel_infrastructure::Keep;
use std::fs::{self, File};
use std::io::{self, Write};
use std::path::{Path, PathBuf};
use std::sync::Arc;

pub struct Folder(PathBuf);

impl Folder {
    pub fn new(path: impl Into<PathBuf>) -> Done<Self> {
        let path = path.into();
        fs::create_dir_all(&path).map_err(wrong)?;
        Ok(Self(path))
    }
}

/// Only takes its name when it is whole in the disk.
fn write(path: &Path, bytes: &[u8]) -> io::Result<()> {
    let half = path.with_extension("half");
    let mut file = File::create(&half)?;
    file.write_all(bytes)?;
    file.sync_all()?;
    fs::rename(half, path)
}

impl Files for Folder {
    fn place(&self, name: &str) -> String {
        self.0.join(name).to_string_lossy().into_owned()
    }

    fn has(&self, name: &str) -> Done<bool> {
        self.0.join(name).try_exists().map_err(wrong)
    }

    fn read(&self, name: &str) -> Done<Vec<u8>> {
        fs::read(self.0.join(name)).map_err(wrong)
    }

    fn write(&self, name: &str, bytes: &[u8]) -> Done<()> {
        write(&self.0.join(name), bytes).map_err(wrong)
    }

    fn remove(&self, name: &str) -> Done<()> {
        match fs::remove_file(self.0.join(name)) {
            Err(e) if e.kind() != io::ErrorKind::NotFound => Err(wrong(e)),
            _ => Ok(()),
        }
    }

    fn rename(&self, from: &str, to: &str) -> Done<()> {
        fs::rename(self.0.join(from), self.0.join(to)).map_err(wrong)
    }

    fn keeper(&self) -> Keep {
        let path = self.0.join(BEFORE);
        Arc::new(move |bytes| write(&path, bytes).map_err(|e| e.to_string()))
    }
}
