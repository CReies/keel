//! Transactions as a CSV that a spreadsheet opens as is. Keel can also read it back.

use keel_application::error::{AppError, AppResult};
use keel_application::export::ExportReads;
use keel_application::transactions::TransactionFilter;
use keel_domain::transactions::TransactionKind;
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

pub fn write(s: &dyn ExportReads, f: &TransactionFilter) -> AppResult<Vec<u8>> {
    let failed = |e: csv::Error| AppError::Internal(format!("csv: {e}"));
    // Excel needs the mark to read the accents, and in Colombia it separates with semicolons.
    let mut w =
        csv::WriterBuilder::new().delimiter(b';').from_writer("\u{feff}".as_bytes().to_vec());
    w.write_record(HEADERS).map_err(failed)?;
    s.export(f, &mut |r| {
        w.write_record([
            r.date,
            kind_name(&r.kind)?.to_owned(),
            plain(r.account),
            r.currency,
            amount(r.amount),
            plain(r.category),
            plain(r.child),
            plain(r.description),
            plain(r.note),
            plain(r.tags),
            if r.verified { "Sí" } else { "No" }.to_owned(),
            r.id,
        ])
        .map_err(failed)
    })?;
    w.into_inner().map_err(|e| AppError::Internal(format!("csv: {e}")))
}

fn kind_name(code: &str) -> AppResult<&'static str> {
    Ok(match TransactionKind::from_code(code) {
        Some(TransactionKind::Opening) => "Saldo inicial",
        Some(TransactionKind::Income) => "Ingreso",
        Some(TransactionKind::Expense) => "Gasto",
        Some(TransactionKind::Transfer) => "Transferencia",
        Some(TransactionKind::Adjustment) => "Ajuste",
        None => return Err(AppError::Internal(format!("unknown kind: {code}"))),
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
