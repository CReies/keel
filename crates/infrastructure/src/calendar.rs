use crate::{error::ApiResult, sqlite::Sqlite};
use jiff::civil::Date;
pub use keel_application::calendar::CalendarItem;
use keel_application::calendar::{self, Calendar, CalendarReads, CardDue};
use rusqlite::Connection;

impl CalendarReads for Sqlite<'_> {
    fn card_dues(&self, today: Date) -> keel_application::error::AppResult<Vec<CardDue>> {
        Ok(crate::cards::dues(self.0, today)?)
    }
}

pub(crate) fn build(c: &Connection, from: Date, to: Date, today: Date) -> ApiResult<Calendar> {
    Ok(calendar::build(&Sqlite(c), from, to, today)?)
}
