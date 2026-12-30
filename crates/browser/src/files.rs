//! The files that the browser keeps. The one in use is never without a whole copy beside it while it changes.

use rsqlite_vfs::{VfsFilesManager, transfer::DbTransfer};
use sqlite_wasm_rs::WasmOsCallback;
use sqlite_wasm_vfs::sahpool::{OpfsSAHPoolCfg, OpfsSAHPoolUtil, install};
use std::cell::RefCell;
use std::rc::Rc;
use wasm_bindgen::JsError;

pub const CURRENT: &str = "keel.db";
/// What there was before the last big change: another version, an import, or a copy that was put back.
pub const BEFORE: &str = "before.db";
const INCOMING: &str = "incoming.db";

/// The files of this worker, that has them for as long as it lives.
#[derive(Clone)]
pub struct Files(Rc<OpfsSAHPoolUtil>);

thread_local! {
    static TAKEN: RefCell<Option<Files>> = const { RefCell::new(None) };
}

/// The copy from before a big change, for whoever only has the state of Keel.
pub fn keep(bytes: &[u8]) -> Result<(), String> {
    let files = TAKEN.with_borrow(Clone::clone).ok_or("the files are not open")?;
    let kept = files.0.remove(BEFORE).map_err(|e| e.to_string());
    kept.and_then(|_| files.0.import_db(BEFORE, bytes).map_err(|e| e.to_string()))
}

impl Files {
    /// Only one tab can have them: in another one it fails.
    pub async fn take() -> Result<Self, JsError> {
        let pool = install::<WasmOsCallback>(&OpfsSAHPoolCfg::default(), true).await?;
        let files = Self(Rc::new(pool));
        files.finish()?;
        TAKEN.set(Some(files.clone()));
        Ok(files)
    }

    /// What there was before the last big change, if there was one.
    pub fn before(&self) -> Result<Option<Vec<u8>>, JsError> {
        let is_there = self.0.contains(BEFORE)?;
        Ok(if is_there { Some(self.0.export_db(BEFORE)?) } else { None })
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

    /// The same with one that only adds to it, as what the other devices did: the copy from before stays as it was.
    pub fn renew(&self, bytes: &[u8]) -> Result<(), JsError> {
        self.forget(INCOMING)?;
        self.0.import_db(INCOMING, bytes)?;
        self.forget(CURRENT)?;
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
