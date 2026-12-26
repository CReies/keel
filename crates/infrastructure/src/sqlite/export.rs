use super::{Sqlite, internal};
use crate::sqlite::transactions::filter::{Bound, MATCHES};
use keel_application::error::AppResult;
use keel_application::export::{ExportReads, ExportRow};
use keel_application::transactions::TransactionFilter;

impl ExportReads for Sqlite<'_> {
    fn export(
        &self,
        f: &TransactionFilter,
        write: &mut dyn FnMut(ExportRow) -> AppResult<()>,
    ) -> AppResult<()> {
        let mut s = self.0.prepare_cached(&format!(
        "SELECT coalesce(p.date, m.date), m.kind, a.name, a.currency, p.amount,
                coalesce(parent.name, k.name, ''), iif(parent.id IS NULL, '', k.name),
                m.description, m.note,
                coalesce((SELECT group_concat(e.name, ', ' ORDER BY e.name) FROM transaction_tags me
                          JOIN tags e ON e.id = me.tag_id WHERE me.transaction_id = m.id), ''),
                EXISTS (SELECT 1 FROM verified v
                        WHERE v.transaction_id = m.id AND v.account_id = p.account_id
                          AND v.amount = (SELECT sum(amount) FROM entries o
                                         WHERE o.transaction_id = m.id AND o.account_id = p.account_id)),
                m.id
         FROM transactions m
         JOIN entries p ON p.transaction_id = m.id AND (:account IS NULL OR p.account_id = :account)
         JOIN accounts a ON a.id = p.account_id
         LEFT JOIN categories k ON k.id = p.category_id
         LEFT JOIN categories parent ON parent.id = k.parent_id
         WHERE {MATCHES}
         ORDER BY m.date DESC, m.created_at DESC, m.id DESC, p.id"
    )).map_err(internal)?;
        let mut rows = s.query(Bound::new(f).params().as_slice()).map_err(internal)?;
        while let Some(r) = rows.next().map_err(internal)? {
            write(ExportRow {
                date: r.get(0).map_err(internal)?,
                kind: r.get(1).map_err(internal)?,
                account: r.get(2).map_err(internal)?,
                currency: r.get(3).map_err(internal)?,
                amount: r.get(4).map_err(internal)?,
                category: r.get(5).map_err(internal)?,
                child: r.get(6).map_err(internal)?,
                description: r.get(7).map_err(internal)?,
                note: r.get(8).map_err(internal)?,
                tags: r.get(9).map_err(internal)?,
                verified: r.get(10).map_err(internal)?,
                id: r.get(11).map_err(internal)?,
            })?;
        }
        Ok(())
    }
}
