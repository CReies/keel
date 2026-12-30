//! What the devices of a person do to end up with the same.

use crate::{Keel, Open, changes, files, open, with, wrong};
use js_sys::Uint8Array;
use keel_infrastructure::sqlite::changes::again::{self, Own};
use keel_infrastructure::sqlite::changes::shared::Shared;
use keel_infrastructure::{db, schedules};
use wasm_bindgen::prelude::*;

/// Does it as the device that wrote it did. The reason, if it could not.
async fn repeat(o: &Open, s: &Shared) -> Result<Option<String>, JsError> {
    let c = s.change.clone();
    if c.method == changes::AUTOMATIC {
        let (id, date) = c.path.rsplit_once('/').ok_or_else(|| JsError::new("damaged"))?;
        let date = date.parse().map_err(wrong)?;
        let done = schedules::occurrences::record_again(&o.state, id.into(), date).await;
        // Someone else answered that date before: there is nothing to choose.
        return Ok(done.err().map(|x| x.to_string()));
    }
    let answer = Keel::ask(o.routes.clone(), c.method, c.path, c.kind, c.body).await?;
    let said = || String::from_utf8_lossy(&answer.body).into_owned();
    Ok((answer.status >= 400).then(said))
}

#[wasm_bindgen]
impl Keel {
    /// From here on it notes what it writes, with that name among the devices.
    pub fn follow(&self, name: &str) -> Result<(), JsError> {
        self.current()?.state.db.with(|c| changes::follow(c, name)).map_err(wrong)
    }

    /// Its name among the devices. None if it shares nothing.
    pub fn device(&self) -> Result<Option<String>, JsError> {
        self.current()?.state.db.with(changes::device).map_err(wrong)
    }

    /// Leaves what there is as the copy from before: joining the others replaces it.
    pub fn keep(&self) -> Result<(), JsError> {
        files::keep(&self.copy()?).map_err(wrong)
    }

    /// What this device wrote after that number, each one ready to be sent.
    pub fn wrote(&self, after: f64) -> Result<Vec<Uint8Array>, JsError> {
        let own = self.current()?.state.db.with(Own::of).map_err(wrong)?;
        let own = own.ok_or_else(|| JsError::new("alone"))?;
        #[allow(clippy::cast_precision_loss)]
        let new = own.wrote().iter().filter(|s| s.number as f64 > after);
        new.map(|s| Ok(Uint8Array::from(&*s.pack().map_err(wrong)?))).collect()
    }

    /// Leaves what results from doing the changes of everyone, over a copy or from nothing.
    /// How many could not be done. If it fails, nothing changes.
    pub async fn join(
        &self,
        copy: Option<Vec<u8>>,
        others: Vec<Uint8Array>,
    ) -> Result<usize, JsError> {
        let own = self.current()?.state.db.with(Own::of).map_err(wrong)?;
        let own = own.ok_or_else(|| JsError::new("alone"))?;
        let copy = copy.map(|b| db::from_copy(&b)).transpose().map_err(wrong)?;
        let db = db::Db::in_memory(copy.as_deref()).map_err(wrong)?;
        let others: Vec<Vec<u8>> = others.iter().map(Uint8Array::to_vec).collect();
        let left = db.with(|c| again::missing(c, &own, &others)).map_err(wrong)?;
        let new = with(db, |_| Ok(())).await?;
        for s in left.map_err(wrong)? {
            changes::doing(Some(s.change.clone()));
            let refused = repeat(&new, &s).await;
            changes::doing(None);
            let refused = refused?;
            new.state.db.with(|c| again::settle(c, &s, refused.as_deref())).map_err(wrong)?;
        }
        let refused = new.state.db.with(|c| {
            own.put_back(c)?;
            again::refused(c)
        });
        let (refused, bytes) = (refused.map_err(wrong)?, new.state.db.bytes().map_err(wrong)?);
        self.open.replace(None);
        let renewed = self.files.renew(&bytes);
        let opened = open(&self.files).await?;
        self.open.replace(Some(opened));
        renewed.map(|()| refused)
    }
}
