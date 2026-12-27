use crate::{error::ApiResult, import::Record, sqlite::Sqlite};
use keel_application::cards::statements;
use keel_domain::{
    cards::CardNature,
    statements::{CardStatement, Product},
};
use rusqlite::Connection;
pub fn category_for(c: &Connection, nature: CardNature) -> ApiResult<Option<String>> {
    Ok(statements::category_for(&Sqlite(c), nature)?)
}

pub fn save_imported(
    r: &Record,
    id: &str,
    product: Product,
    statements: &[&CardStatement],
) -> ApiResult<()> {
    Ok(statements::save_imported(&Sqlite(r.c), &r.id, id, product, statements)?)
}

pub fn revert_import(c: &Connection, id: &str) -> ApiResult<()> {
    Ok(statements::revert_import(&Sqlite(c), id)?)
}
