//! Transactions as a CSV that a spreadsheet opens as is. Keel can also read it back.

use crate::AppState;
use crate::error::{ApiError, ApiResult};
use crate::transactions::{MATCHES, TransactionFilter};
use axum::{
    extract::{Query, State},
    http::header,
    response::IntoResponse,
};
use keel_core::transaction::TransactionKind;
use rusqlite::{Connection, named_params};

const HEADERS: [&str; 12] = [
    "Fecha",
    "Tipo",
    "Cuenta",
    "Moneda",
    "Monto",
    "Categoría",
    "Subcategoría",
    "Descripción",
    "Nota",
    "Etiquetas",
    "Confirmado",
    "Movimiento",
];

pub async fn transactions(
    State(e): State<AppState>,
    Query(f): Query<TransactionFilter>,
) -> ApiResult<impl IntoResponse> {
    let name = format!("keel-movimientos-{}.csv", e.clock.today());
    let csv = e.db.read(move |c| write(c, &f)).await?;
    let headers = [
        (header::CONTENT_TYPE, "text/csv; charset=utf-8".to_owned()),
        (header::CONTENT_DISPOSITION, format!("attachment; filename=\"{name}\"")),
    ];
    Ok((headers, csv))
}

/// One row per entry: adding up the rows of an account gives its balance.
/// With a filter by account, only what touches that account.
fn write(c: &Connection, f: &TransactionFilter) -> ApiResult<Vec<u8>> {
    let failed = |e: csv::Error| ApiError::Internal(format!("csv: {e}"));
    // Excel needs the mark to read the accents, and in Colombia it separates with semicolons.
    let mut w =
        csv::WriterBuilder::new().delimiter(b';').from_writer("\u{feff}".as_bytes().to_vec());
    w.write_record(HEADERS).map_err(failed)?;
    let mut s = c.prepare_cached(&format!(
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
         ORDER BY m.date DESC, m.id DESC, p.id"
    ))?;
    let mut rows = s.query(named_params! {
        ":from": f.from.map(|d| d.to_string()),
        ":to": f.to.map(|d| d.to_string()),
        ":kind": f.kind.map(TransactionKind::code),
        ":pattern": f.pattern(),
        ":account": f.account_id,
        ":category": f.category_id,
        ":direct": f.direct,
        ":tag": f.tag,
        ":verified": f.verified,
    })?;
    while let Some(r) = rows.next()? {
        let text = |i: usize| -> rusqlite::Result<String> { Ok(plain(r.get(i)?)) };
        let kind: String = r.get(1)?;
        w.write_record([
            r.get(0)?,
            kind_name(&kind)?.to_owned(),
            text(2)?,
            r.get(3)?,
            amount(r.get(4)?),
            text(5)?,
            text(6)?,
            text(7)?,
            text(8)?,
            text(9)?,
            if r.get(10)? { "Sí" } else { "No" }.to_owned(),
            r.get(11)?,
        ])
        .map_err(failed)?;
    }
    w.into_inner().map_err(|e| ApiError::Internal(format!("csv: {e}")))
}

fn kind_name(code: &str) -> ApiResult<&'static str> {
    Ok(match TransactionKind::from_code(code) {
        Some(TransactionKind::Opening) => "Saldo inicial",
        Some(TransactionKind::Income) => "Ingreso",
        Some(TransactionKind::Expense) => "Gasto",
        Some(TransactionKind::Transfer) => "Transferencia",
        Some(TransactionKind::Adjustment) => "Ajuste",
        None => return Err(ApiError::Internal(format!("unknown kind: {code}"))),
    })
}

/// Without a thousands separator, so that nobody has to guess.
fn amount(cents: i64) -> String {
    let sign = if cents < 0 { "-" } else { "" };
    let n = cents.unsigned_abs();
    format!("{sign}{},{:02}", n / 100, n % 100)
}

/// A spreadsheet would run a text that begins like a formula, and descriptions come from outside.
fn plain(text: String) -> String {
    if text.starts_with(['=', '+', '-', '@', '\t', '\r']) { format!("'{text}") } else { text }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn writes_amounts_with_a_decimal_comma() {
        let all = [0, 5, -5, -1_234_550, 100, i64::MIN].map(amount);
        assert_eq!(all, ["0,00", "0,05", "-0,05", "-12345,50", "1,00", "-92233720368547758,08"]);
    }

    #[test]
    fn no_text_becomes_a_formula() {
        assert_eq!(plain("=1+1".into()), "'=1+1");
        assert_eq!(plain("Café - 2".into()), "Café - 2");
    }
}
