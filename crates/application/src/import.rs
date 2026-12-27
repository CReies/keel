use keel_domain::{statements::Row, text::normalize};
use std::collections::HashMap;
/// Identity of each row. Two identical purchases on the same day are told apart by their order.
#[derive(Default)]
pub struct RowKeys(HashMap<String, usize>);

impl RowKeys {
    pub fn of(&mut self, account_id: &str, f: &Row) -> String {
        let base = format!("{account_id}|{}|{}|{}", f.date, f.amount, normalize(&f.description));
        let n = self.0.entry(base.clone()).or_default();
        *n += 1;
        format!("{base}|{n}")
    }
}
