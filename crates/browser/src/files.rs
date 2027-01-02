//! The files that the browser keeps for the worker of this page.

use keel_device::files::{BEFORE, Files};
use keel_device::{Done, Failed};
use keel_infrastructure::Keep;
use rsqlite_vfs::{VfsFilesManager, transfer::DbTransfer};
use sqlite_wasm_rs::WasmOsCallback;
use sqlite_wasm_vfs::sahpool::{OpfsSAHPoolCfg, OpfsSAHPoolUtil, install};
use std::cell::RefCell;
use std::rc::Rc;
use std::sync::Arc;
use wasm_bindgen::JsError;

/// The files of this worker, that has them for as long as it lives.
#[derive(Clone)]
pub struct Pool(Rc<OpfsSAHPoolUtil>);

thread_local! {
    static TAKEN: RefCell<Option<Pool>> = const { RefCell::new(None) };
}

fn wrong(e: impl std::fmt::Display) -> Failed {
    Failed(e.to_string())
}

impl Pool {
    /// Only one tab can have them: in another one it fails.
    pub async fn take() -> Result<Self, JsError> {
        let pool = install::<WasmOsCallback>(&OpfsSAHPoolCfg::default(), true).await?;
        let files = Self(Rc::new(pool));
        TAKEN.set(Some(files.clone()));
        Ok(files)
    }
}

impl Files for Pool {
    fn place(&self, name: &str) -> String {
        name.into()
    }

    fn has(&self, name: &str) -> Done<bool> {
        self.0.contains(name).map_err(wrong)
    }

    fn read(&self, name: &str) -> Done<Vec<u8>> {
        self.0.export_db(name).map_err(wrong)
    }

    fn write(&self, name: &str, bytes: &[u8]) -> Done<()> {
        self.remove(name)?;
        self.0.import_db(name, bytes).map_err(wrong)
    }

    fn remove(&self, name: &str) -> Done<()> {
        self.0.remove(name).map(|_| ()).map_err(wrong)
    }

    fn rename(&self, from: &str, to: &str) -> Done<()> {
        self.0.rename(from, to).map(|_| ()).map_err(wrong)
    }

    fn keeper(&self) -> Keep {
        // What is kept in the state of Keel has to be able to change thread, and the files cannot.
        Arc::new(|bytes| {
            let files = TAKEN.with_borrow(Clone::clone).ok_or("the files are not open")?;
            files.write(BEFORE, bytes).map_err(|e| e.to_string())
        })
    }
}
