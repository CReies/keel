//! Transactions as a CSV that a spreadsheet opens as is. Keel can also read it back.

use keel_application::error::{AppError, AppResult};
use keel_application::export::ExportReads;
use keel_application::language::LanguageReads;
use keel_application::region::RegionReads;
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

pub fn write(
    s: &(impl ExportReads + RegionReads + LanguageReads + ?Sized),
    f: &TransactionFilter,
) -> AppResult<Vec<u8>> {
    let failed = |e: csv::Error| AppError::Internal(format!("csv: {e}"));
    let language = s.language()?;
    let decimal = s.region()?.numbers.decimal();
    // Excel needs the mark to read the accents, and separates with semicolons where the comma is for
    // the decimals.
    let delimiter = if decimal == ',' { b';' } else { b',' };
    let mut w =
        csv::WriterBuilder::new().delimiter(delimiter).from_writer("\u{feff}".as_bytes().to_vec());
    w.write_record(HEADERS.map(|h| language.say(h))).map_err(failed)?;
    s.export(f, &mut |r| {
        w.write_record([
            r.date,
            language.say(kind_name(&r.kind)?).to_owned(),
            plain(r.account),
            r.currency,
            amount(r.amount, decimal),
            plain(r.category),
            plain(r.child),
            plain(r.description),
            plain(r.note),
            plain(r.tags),
            language.say(if r.verified { "Sí" } else { "No" }).to_owned(),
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
fn amount(cents: i64, decimal: char) -> String {
    let sign = if cents < 0 { "-" } else { "" };
    let n = cents.unsigned_abs();
    format!("{sign}{}{decimal}{:02}", n / 100, n % 100)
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
        let all = [0, 5, -5, -1_234_550, 100, i64::MIN].map(|n| amount(n, ','));
        assert_eq!(all, ["0,00", "0,05", "-0,05", "-12345,50", "1,00", "-92233720368547758,08"]);
        assert_eq!(amount(-1_234_550, '.'), "-12345.50");
    }

    #[test]
    fn no_text_becomes_a_formula() {
        assert_eq!(plain("=1+1".into()), "'=1+1");
        assert_eq!(plain("Café - 2".into()), "Café - 2");
    }
}
