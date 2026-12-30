//! The files that the browser keeps. The one in use is never without a whole copy beside it while it changes.

use rsqlite_vfs::{VfsFilesManager, transfer::DbTransfer};
use sqlite_wasm_rs::WasmOsCallback;
use sqlite_wasm_vfs::sahpool::{OpfsSAHPoolCfg, OpfsSAHPoolUtil, install};
use wasm_bindgen::JsError;

pub const CURRENT: &str = "keel.db";
/// What there was before the last big change: another version, or a copy that was put back.
pub const BEFORE: &str = "before.db";
const INCOMING: &str = "incoming.db";

pub struct Files(OpfsSAHPoolUtil);

impl Files {
    /// Only one tab can have them: in another one it fails.
    pub async fn take() -> Result<Self, JsError> {
        let files = Self(install::<WasmOsCallback>(&OpfsSAHPoolCfg::default(), true).await?);
        files.finish()?;
        Ok(files)
    }

    pub fn forget(&self, name: &str) -> Result<(), JsError> {
        self.0.remove(name)?;
        Ok(())
    }

    /// Puts another one in the place of the current one, which has to be closed.
    pub fn replace(&self, bytes: &[u8]) -> Result<(), JsError> {
        self.forget(INCOMING)?;
        self.0.import_db(INCOMING, bytes)?;
        self.forget(BEFORE)?;
        self.0.rename(CURRENT, BEFORE)?;
        self.finish()
    }

    /// The tab may have been closed in the middle of a change.
    fn finish(&self) -> Result<(), JsError> {
        if self.0.contains(CURRENT)? {
            return self.forget(INCOMING);
        }
        for name in [INCOMING, BEFORE] {
            if self.0.contains(name)? {
                self.0.rename(name, CURRENT)?;
                return Ok(());
            }
        }
        Ok(())
    }
}
