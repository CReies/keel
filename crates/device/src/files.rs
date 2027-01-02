//! The files that a device keeps. The one in use is never without a whole copy beside it while it changes.

use crate::Done;
use keel_infrastructure::Keep;

pub const CURRENT: &str = "keel.db";
/// What there was before the last big change: another version, an import, or a copy that was put back.
pub const BEFORE: &str = "before.db";
const INCOMING: &str = "incoming.db";

/// Where a device leaves them.
pub trait Files {
    /// How SQLite calls that file.
    fn place(&self, name: &str) -> String;
    fn has(&self, name: &str) -> Done<bool>;
    fn read(&self, name: &str) -> Done<Vec<u8>>;
    /// Over whatever there was with that name.
    fn write(&self, name: &str, bytes: &[u8]) -> Done<()>;
    /// Also when it is not there.
    fn remove(&self, name: &str) -> Done<()>;
    fn rename(&self, from: &str, to: &str) -> Done<()>;
    /// Leaves [`BEFORE`], for whoever only has the state of Keel.
    fn keeper(&self) -> Keep;
}

/// Puts another one in the place of the current one, which has to be closed.
pub fn replace(files: &impl Files, bytes: &[u8]) -> Done<()> {
    files.write(INCOMING, bytes)?;
    files.remove(BEFORE)?;
    files.rename(CURRENT, BEFORE)?;
    finish(files)
}

/// The same with one that only adds to it, as what the other devices did: the copy from before stays as it was.
pub fn renew(files: &impl Files, bytes: &[u8]) -> Done<()> {
    files.write(INCOMING, bytes)?;
    files.remove(CURRENT)?;
    finish(files)
}

/// Keel may have been closed in the middle of a change.
pub fn finish(files: &impl Files) -> Done<()> {
    if files.has(CURRENT)? {
        return files.remove(INCOMING);
    }
    for name in [INCOMING, BEFORE] {
        if files.has(name)? {
            return files.rename(name, CURRENT);
        }
    }
    Ok(())
}
