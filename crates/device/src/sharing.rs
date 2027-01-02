//! What the devices of a person do to end up with the same.

use crate::files::{self, Files};
use crate::{Asked, Done, Keel, Open, ask, changes, open, with, wrong};
use jiff::Timestamp;
use keel_infrastructure::sqlite::changes::again::{self, Own};
use keel_infrastructure::sqlite::changes::{Change, shared::Shared};
use keel_infrastructure::sqlite::changes::{refused, same, sent};
use keel_infrastructure::{db, schedules};
use std::sync::Arc;

/// Does it as the device that wrote it did. The reason, if it could not.
async fn repeat(o: &Open, s: &Shared) -> Done<Option<String>> {
    let c = s.change.clone();
    if c.method == changes::AUTOMATIC {
        let (id, date) = c.path.rsplit_once('/').ok_or_else(|| wrong("damaged"))?;
        let date = date.parse().map_err(wrong)?;
        // Someone else answered that date before: there is nothing to choose.
        let _ = schedules::occurrences::record_again(&o.state, id.into(), date).await;
        return Ok(None);
    }
    if c.method == refused::CHOSEN {
        let (device, number) = c.path.rsplit_once('/').ok_or_else(|| wrong("damaged"))?;
        let number = number.parse().map_err(wrong)?;
        refused::forget(&o.state.db, device.into(), number).await.map_err(wrong)?;
        return Ok(None);
    }
    let is_delete = c.method == "DELETE";
    let asked = Asked { method: c.method, path: c.path, kind: c.kind, body: c.body };
    let answer = ask(o.routes.clone(), asked).await?;
    // Someone else deleted it before: it is what both wanted.
    if is_delete && answer.status == 404 {
        return Ok(None);
    }
    if answer.status == 409 && o.state.db.with(|d| same::is_there(d, &s.change)).map_err(wrong)? {
        return Ok(None);
    }
    let said = || String::from_utf8_lossy(&answer.body).into_owned();
    Ok((answer.status >= 400).then(said))
}

impl<F: Files> Keel<F> {
    /// From here on it notes what it writes, with that name among the devices.
    pub fn follow(&self, name: &str) -> Done<()> {
        self.current()?.state.db.with(|c| changes::follow(c, name)).map_err(wrong)
    }

    /// Its name among the devices. None if it shares nothing.
    pub fn device(&self) -> Done<Option<String>> {
        self.current()?.state.db.with(changes::device).map_err(wrong)
    }

    /// Leaves what there is as the copy from before: joining the others replaces it.
    pub fn keep(&self) -> Done<()> {
        (self.files.keeper())(&self.copy()?).map_err(wrong)
    }

    /// From here on it shares nothing. What there is stays.
    pub fn leave(&self) -> Done<()> {
        self.current()?.state.db.with(changes::leave_nameless).map_err(wrong)
    }

    /// Those that could not be done and wait for the person, as JSON.
    pub fn refused(&self) -> Done<String> {
        let all = self.current()?.state.db.with(refused::list).map_err(wrong)?;
        serde_json::to_string(&all).map_err(wrong)
    }

    /// The person already chose what to do with that one. The other devices find out too.
    pub async fn forget(&self, device: String, number: i32) -> Done<()> {
        let (db, at) = (self.current()?.state.db, Timestamp::now().as_millisecond());
        changes::doing(Some(Change::chosen(&device, number.into(), at)));
        let done = refused::forget(&db, device, number.into()).await;
        changes::doing(None);
        done.map_err(wrong)
    }

    /// What this device wrote after that number, each one ready to be sent.
    pub fn wrote(&self, after: i64) -> Done<Vec<Vec<u8>>> {
        let own = self.current()?.state.db.with(Own::of).map_err(wrong)?;
        let own = own.ok_or_else(|| wrong("alone"))?;
        let new: Vec<_> = own.wrote().iter().filter(|s| s.number > after).collect();
        if new.iter().any(|s| sent::is_sent(s)) {
            return Err(wrong("sent"));
        }
        new.iter().map(|s| s.pack().map_err(wrong)).collect()
    }

    /// Everything, for the other devices. Only when all that this one wrote is already in Drive.
    pub fn copy_to_share(&self) -> Done<Vec<u8>> {
        db::to_share(&self.copy()?).map_err(wrong)
    }

    /// Leaves what results from doing the changes of everyone, over a copy or from nothing.
    /// How many could not be done. If it fails, nothing changes.
    /// `sent`: that copy lacks some of its own that are only whole in Drive, and they have to come too.
    pub async fn join(&self, copy: Option<Vec<u8>>, others: Vec<Vec<u8>>) -> Done<usize> {
        let own = self.current()?.state.db.with(Own::of).map_err(wrong)?;
        let own = own.ok_or_else(|| wrong("alone"))?;
        let copy = copy.map(|b| db::from_copy(&b)).transpose().map_err(wrong)?;
        let db = db::Db::in_memory(copy.as_deref()).map_err(wrong)?;
        let left = db.with(|c| again::missing(c, &own, &others)).map_err(wrong)?;
        let new = with(db, Arc::new(|_| Ok(()))).await?;
        for mut s in left.map_err(wrong)? {
            s.change = new.state.db.with(|c| same::renamed(c, s.change)).map_err(wrong)?;
            changes::doing(Some(s.change.clone()));
            let why = repeat(&new, &s).await;
            changes::doing(None);
            let why = why?;
            new.state.db.with(|c| again::settle(c, &s, why.as_deref())).map_err(wrong)?;
        }
        let refused = new.state.db.with(|c| {
            own.put_back(c)?;
            again::refused(c)
        });
        let (refused, bytes) = (refused.map_err(wrong)?, new.state.db.bytes().map_err(wrong)?);
        self.open.replace(None);
        let renewed = files::renew(&self.files, &bytes);
        let opened = open(&self.files).await?;
        self.open.replace(Some(opened));
        renewed.map(|()| refused)
    }
}
