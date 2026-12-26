use keel_application::transactions::TransactionFilter;
use keel_domain::text::normalize;
use keel_domain::transactions::TransactionKind;
use rusqlite::ToSql;

/// What a filter asks of the transaction `m`. The list, the export and the search of the assistant
/// share it, with the values of [`Bound`].
pub const MATCHES: &str = "m.deleted_at IS NULL
   AND (:from IS NULL OR m.date >= :from)
   AND (:to IS NULL OR m.date <= :to)
   AND (:kind IS NULL OR m.kind = :kind)
   AND (:pattern IS NULL OR m.search_text LIKE :pattern ESCAPE '\\')
   AND (:account IS NULL OR EXISTS (
         SELECT 1 FROM entries p WHERE p.transaction_id = m.id AND p.account_id = :account))
   AND (:category IS NULL
        OR (:category = 'none' AND m.kind IN ('expense','income') AND EXISTS (
              SELECT 1 FROM entries p WHERE p.transaction_id = m.id
                AND p.role = 'main' AND p.category_id IS NULL))
        OR EXISTS (
              SELECT 1 FROM entries p JOIN categories k ON k.id = p.category_id
              WHERE p.transaction_id = m.id
                AND (k.id = :category OR (:direct IS NOT 1 AND k.parent_id = :category))))
   AND (:tag IS NULL OR EXISTS (
         SELECT 1 FROM transaction_tags me JOIN tags e ON e.id = me.tag_id
         WHERE me.transaction_id = m.id AND e.name = :tag))
   AND (:verified IS NULL OR :verified = EXISTS (
         SELECT 1 FROM verified v WHERE v.transaction_id = m.id AND v.account_id = :account
           AND v.amount = (SELECT sum(amount) FROM entries p
                          WHERE p.transaction_id = m.id AND p.account_id = :account)))";

/// The values of [`MATCHES`].
pub struct Bound<'a> {
    filter: &'a TransactionFilter,
    from: Option<String>,
    to: Option<String>,
    kind: Option<&'static str>,
    pattern: Option<String>,
}

impl<'a> Bound<'a> {
    pub fn new(filter: &'a TransactionFilter) -> Self {
        Self {
            from: filter.from.map(|d| d.to_string()),
            to: filter.to.map(|d| d.to_string()),
            kind: filter.kind.map(TransactionKind::code),
            pattern: pattern(filter.text.as_deref().unwrap_or_default()),
            filter,
        }
    }

    pub fn params(&self) -> Vec<(&'static str, &dyn ToSql)> {
        vec![
            (":from", &self.from),
            (":to", &self.to),
            (":kind", &self.kind),
            (":pattern", &self.pattern),
            (":account", &self.filter.account_id),
            (":category", &self.filter.category_id),
            (":direct", &self.filter.direct),
            (":tag", &self.filter.tag),
            (":verified", &self.filter.verified),
        ]
    }
}

/// The searched text, as a pattern for `LIKE`.
fn pattern(text: &str) -> Option<String> {
    let text = Some(text.trim()).filter(|t| !t.is_empty())?;
    let text = normalize(text).replace('\\', "\\\\").replace('%', "\\%").replace('_', "\\_");
    Some(format!("%{text}%"))
}
