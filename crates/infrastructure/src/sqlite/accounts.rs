use super::Sqlite;
use keel_application::accounts::AccountReads;
use keel_application::error::AppResult;
use keel_domain::money::Currency;
use keel_domain::transactions as entries;
use rusqlite::Row;

impl AccountReads for Sqlite<'_> {
    fn account_for_rules(&self, id: &str) -> AppResult<Option<(entries::Account, bool)>> {
        self.one("SELECT currency, archived FROM accounts WHERE id = ?1", [id], |f| {
            Ok((entries::Account { id: id.to_owned(), currency: currency(f, 0)? }, f.get(1)?))
        })
    }
}

fn currency(f: &Row, i: usize) -> rusqlite::Result<Currency> {
    Currency::from_code(f.get_ref(i)?.as_str()?).ok_or(rusqlite::Error::InvalidQuery)
}
