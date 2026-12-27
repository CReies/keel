use crate::{error::ApiResult, sqlite::Sqlite};
use jiff::civil::Date;
pub use keel_application::calendar::CalendarItem;
use keel_application::calendar::{self, Calendar};
use rusqlite::Connection;

pub(crate) fn build(c: &Connection, from: Date, to: Date, today: Date) -> ApiResult<Calendar> {
    Ok(calendar::build(&Sqlite(c), from, to, today)?)
}
