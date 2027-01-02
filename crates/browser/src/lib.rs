//! Keel inside a dedicated worker: the door from the page to `keel-device`.
#![cfg(target_arch = "wasm32")]

mod files;
mod sharing;
mod vault;

use files::Pool;
use keel_device::Asked;
use wasm_bindgen::prelude::*;

#[wasm_bindgen]
pub struct Keel(keel_device::Keel<Pool>);

#[wasm_bindgen]
pub struct Answer {
    pub status: u16,
    #[wasm_bindgen(getter_with_clone)]
    pub kind: String,
    /// How to save it, when it is a file.
    #[wasm_bindgen(getter_with_clone)]
    pub disposition: String,
    #[wasm_bindgen(getter_with_clone)]
    pub body: Vec<u8>,
}

#[wasm_bindgen]
impl Keel {
    /// Opens what this browser keeps, or starts from nothing.
    pub async fn start() -> Result<Keel, JsError> {
        Ok(Self(keel_device::Keel::start(Pool::take().await?).await?))
    }

    pub async fn answer(
        &self,
        method: String,
        path: String,
        kind: Option<String>,
        body: Vec<u8>,
    ) -> Result<Answer, JsError> {
        let a = self.0.answer(Asked { method, path, kind, body }).await?;
        Ok(Answer { status: a.status, kind: a.kind, disposition: a.disposition, body: a.body })
    }

    /// Records the automatic ones that arrived. How many there were.
    pub async fn catch_up(&self) -> Result<usize, JsError> {
        Ok(self.0.catch_up().await?)
    }

    /// Everything, in a file like the backups of the server.
    pub fn copy(&self) -> Result<Vec<u8>, JsError> {
        Ok(self.0.copy()?)
    }

    /// The copy from before the last big change, if there is one.
    pub fn before(&self) -> Result<Option<Vec<u8>>, JsError> {
        Ok(self.0.before()?)
    }

    /// Puts a copy in the place of what there is, which is kept until the next time.
    pub async fn restore(&self, bytes: Vec<u8>) -> Result<(), JsError> {
        Ok(self.0.restore(bytes).await?)
    }
}
