pub mod statements;
use crate::{error::ApiResult, sqlite::Sqlite};
use jiff::civil::Date;
use keel_application::cards::{self, CardSettings, CardSummary, PendingPurchase, PortfolioReads};
use rusqlite::Connection;

pub fn settings(c: &Connection, id: &str) -> ApiResult<Option<CardSettings>> {
    Ok(Sqlite(c).card_settings(id)?)
}
pub fn all(c: &Connection, today: Date) -> ApiResult<Vec<CardSummary>> {
    Ok(cards::all(&Sqlite(c), today)?)
}
pub fn purchases(
    c: &Connection,
    today: Date,
) -> ApiResult<Vec<(CardSummary, Vec<PendingPurchase>)>> {
    Ok(cards::purchases(&Sqlite(c), today)?)
}
