//! What the devices of a person do to end up with the same, for the page.

use crate::Keel;
use js_sys::Uint8Array;
use wasm_bindgen::prelude::*;

#[wasm_bindgen]
impl Keel {
    /// From here on it notes what it writes, with that name among the devices.
    pub fn follow(&self, name: &str) -> Result<(), JsError> {
        Ok(self.0.follow(name)?)
    }

    /// Its name among the devices. None if it shares nothing.
    pub fn device(&self) -> Result<Option<String>, JsError> {
        Ok(self.0.device()?)
    }

    /// Leaves what there is as the copy from before: joining the others replaces it.
    pub fn keep(&self) -> Result<(), JsError> {
        Ok(self.0.keep()?)
    }

    /// From here on it shares nothing. What there is stays.
    pub fn leave(&self) -> Result<(), JsError> {
        Ok(self.0.leave()?)
    }

    /// Those that could not be done and wait for the person, as JSON.
    pub fn refused(&self) -> Result<String, JsError> {
        Ok(self.0.refused()?)
    }

    /// The person already chose what to do with that one. The other devices find out too.
    pub async fn forget(&self, device: String, number: i32) -> Result<(), JsError> {
        Ok(self.0.forget(device, number).await?)
    }

    /// What this device wrote after that number, each one ready to be sent.
    #[allow(clippy::cast_possible_truncation)]
    pub fn wrote(&self, after: f64) -> Result<Vec<Uint8Array>, JsError> {
        // The numbers of the page are all like that. None gets to where they stop being whole.
        let new = self.0.wrote(after as i64)?;
        Ok(new.iter().map(|s| Uint8Array::from(&**s)).collect())
    }

    /// Everything, for the other devices. Only when all that this one wrote is already in Drive.
    pub fn copy_to_share(&self) -> Result<Vec<u8>, JsError> {
        Ok(self.0.copy_to_share()?)
    }

    /// Leaves what results from doing the changes of everyone. How many could not be done.
    pub async fn join(
        &self,
        copy: Option<Vec<u8>>,
        others: Vec<Uint8Array>,
    ) -> Result<usize, JsError> {
        let others = others.iter().map(Uint8Array::to_vec).collect();
        Ok(self.0.join(copy, others).await?)
    }
}
