//! CSV with its columns in any order.

use super::MAX_ROWS;
use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::http::JsonBody;
use axum::{Json, extract::Path};
use jiff::civil::Date;
use keel_domain::statements::Row;
use keel_domain::text::{
    DateFormat, Decimal, detect_date, detect_decimal, normalize, parse_amount, parse_date,
};
use rusqlite::OptionalExtension;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct CsvOptions {
    /// A single character.
    pub separator: String,
    /// How many rows come before the data, counting the headers.
    pub skip: usize,
    pub date: usize,
    pub description: Option<usize>,
    pub amount: AmountColumns,
    pub balance: Option<usize>,
    pub date_format: DateFormat,
    pub decimal: Decimal,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(tag = "layout", rename_all = "snake_case")]
#[ts(export, export_to = "import/")]
pub enum AmountColumns {
    /// One signed column. `invert` if the bank shows expenses as positive.
    Single {
        column: usize,
        invert: bool,
    },
    Split {
        outflow: usize,
        inflow: usize,
    },
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct CsvInput {
    text: String,
    /// Without them the saved template is used, or they are inferred.
    options: Option<CsvOptions>,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct ParsedCsv {
    /// Empty where the file has none.
    pub headers: Vec<String>,
    pub sample: Vec<Vec<String>>,
    pub options: CsvOptions,
    pub template: Option<String>,
    pub rows: Vec<Row>,
    pub ignored: Vec<IgnoredRow>,
    pub final_balance: Option<i64>,
}

#[derive(Serialize, TS)]
#[ts(export, export_to = "import/")]
pub struct IgnoredRow {
    pub line: usize,
    pub reason: IgnoreReason,
}

/// What kept the row from being read.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "import/")]
pub enum IgnoreReason {
    Date,
    Amount,
    ZeroAmount,
}

const SEPARATORS: [char; 4] = [';', '\t', ',', '|'];

pub async fn read(e: AppState, JsonBody(d): JsonBody<CsvInput>) -> ApiResult<Json<ParsedCsv>> {
    check_size(&d.text)?;
    e.db.read(move |c| {
        let inferred = infer(&d.text);
        let mut template = None;
        let options = match (d.options, &inferred) {
            (Some(o), _) => o,
            (None, Some(o)) => {
                let headers = headers(&d.text, o)?.join("|");
                let saved: Option<(String, String)> = c
                    .query_row(
                        "SELECT name, options FROM csv_templates WHERE headers = ?1 LIMIT 1",
                        [normalize(&headers)],
                        |f| Ok((f.get(0)?, f.get(1)?)),
                    )
                    .optional()?;
                match saved.and_then(|(n, o)| Some((n, serde_json::from_str(&o).ok()?))) {
                    Some((name, o)) => {
                        template = Some(name);
                        o
                    }
                    None => o.clone(),
                }
            }
            (None, None) => {
                return Err(ApiError::Invalid(ErrorCode::CsvColumnsNotFound));
            }
        };
        let mut parsed = interpret(&d.text, options)?;
        parsed.template = template;
        Ok(Json(parsed))
    })
    .await
}

#[derive(Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct CsvTemplate {
    headers: Vec<String>,
    options: CsvOptions,
}

pub async fn save_template(
    e: AppState,
    Path(name): Path<String>,
    JsonBody(p): JsonBody<CsvTemplate>,
) -> ApiResult<Json<()>> {
    let name = name.trim().to_owned();
    if name.is_empty() || name.chars().count() > 60 {
        return Err(ApiError::Invalid(ErrorCode::NameLength));
    }
    let options =
        serde_json::to_string(&p.options).map_err(|x| ApiError::Internal(x.to_string()))?;
    e.db.write(move |c| {
        let headers = normalize(&p.headers.join("|"));
        c.execute("DELETE FROM csv_templates WHERE headers = ?1", [&headers])?;
        c.execute(
            "INSERT INTO csv_templates (name, headers, options) VALUES (?1, ?2, ?3)
             ON CONFLICT DO UPDATE SET headers = excluded.headers, options = excluded.options",
            [&name, &headers, &options],
        )?;
        Ok(Json(()))
    })
    .await
}

/// Counts what may start a row or a cell, before taking the memory they would need.
pub(super) fn check_size(text: &str) -> ApiResult<()> {
    let (mut rows, mut cells) = (0_usize, 0_usize);
    for b in text.bytes() {
        rows += usize::from(b == b'\n');
        cells += usize::from(matches!(b, b',' | b';' | b'\t' | b'|'));
    }
    if rows > MAX_ROWS || cells > 10 * MAX_ROWS {
        return Err(ApiError::Invalid(ErrorCode::TooManyRows));
    }
    Ok(())
}

pub(super) fn cells(text: &str, separator: char) -> ApiResult<Vec<Vec<String>>> {
    let separator =
        u8::try_from(separator).map_err(|_| ApiError::Invalid(ErrorCode::SeparatorNotSupported))?;
    csv::ReaderBuilder::new()
        .delimiter(separator)
        .has_headers(false)
        .flexible(true)
        .from_reader(text.trim_start_matches('\u{feff}').as_bytes())
        .records()
        .map(|r| r.map(|r| r.iter().map(|x| x.trim().to_owned()).collect()))
        .collect::<Result<_, _>>()
        .map_err(|_| ApiError::Invalid(ErrorCode::NotCsv))
}

fn separator(o: &CsvOptions) -> ApiResult<char> {
    o.separator.chars().next().ok_or(ApiError::Invalid(ErrorCode::MissingSeparator))
}

fn headers(text: &str, o: &CsvOptions) -> ApiResult<Vec<String>> {
    let mut rows = cells(text, separator(o)?)?;
    let width = rows.iter().map(Vec::len).max().unwrap_or(0);
    let mut row =
        if o.skip > 0 && o.skip <= rows.len() { rows.swap_remove(o.skip - 1) } else { vec![] };
    row.resize(width, String::new());
    Ok(row)
}

fn interpret(text: &str, o: CsvOptions) -> ApiResult<ParsedCsv> {
    let headers = headers(text, &o)?;
    let cells = cells(text, separator(&o)?)?;
    let mut rows = vec![];
    let mut ignored = vec![];
    let mut balances: Vec<(Date, i64)> = vec![];
    for (i, row) in cells.iter().enumerate().skip(o.skip) {
        if row.iter().all(String::is_empty) {
            continue;
        }
        let cell = |n: usize| row.get(n).map_or("", String::as_str);
        let mut ignore = |reason| ignored.push(IgnoredRow { line: i + 1, reason });
        let Some(date) = parse_date(cell(o.date), o.date_format) else {
            ignore(IgnoreReason::Date);
            continue;
        };
        let amount = match o.amount {
            AmountColumns::Single { column, invert } => {
                parse_amount(cell(column), o.decimal).map(|m| if invert { -m } else { m })
            }
            AmountColumns::Split { outflow, inflow } => {
                let read = |n| match cell(n) {
                    "" | "-" => Some(0),
                    t => parse_amount(t, o.decimal).map(i64::abs),
                };
                read(inflow).zip(read(outflow)).map(|(e, s)| e - s)
            }
        };
        let Some(amount) = amount else {
            ignore(IgnoreReason::Amount);
            continue;
        };
        if let Some(s) = o.balance.and_then(|n| parse_amount(cell(n), o.decimal)) {
            balances.push((date, s));
        }
        if amount == 0 {
            ignore(IgnoreReason::ZeroAmount);
            continue;
        }
        let description = o.description.map_or("", cell).split_whitespace().collect::<Vec<_>>();
        rows.push(Row { date, description: description.join(" "), amount, nature: None });
    }
    // The file may run from newest to oldest.
    let final_balance = match (balances.first(), balances.last()) {
        (Some(a), Some(b)) => Some(if a.0 > b.0 { a.1 } else { b.1 }),
        _ => None,
    };
    let sample = cells.into_iter().skip(o.skip).take(4).collect();
    Ok(ParsedCsv { headers, sample, options: o, template: None, rows, ignored, final_balance })
}

fn infer(text: &str) -> Option<CsvOptions> {
    SEPARATORS.into_iter().find_map(|s| infer_with(text, s))
}

fn infer_with(text: &str, separator: char) -> Option<CsvOptions> {
    let rows = cells(text, separator).ok()?;
    let is_date = |t: &str| t.len() >= 6 && detect_date(&[t]).is_some();
    let is_amount = |t: &str| {
        t.contains(|c: char| c.is_ascii_digit())
            && !is_date(t)
            && [Decimal::Comma, Decimal::Dot].iter().any(|d| parse_amount(t, *d).is_some())
    };
    let skip =
        rows.iter().position(|f| f.iter().any(|t| is_date(t)) && f.iter().any(|t| is_amount(t)))?;
    let data = &rows[skip..];
    let width = data[0].len();
    let column = |i: usize| -> Vec<&str> {
        data.iter().filter_map(|f| f.get(i)).map(String::as_str).filter(|t| !t.is_empty()).collect()
    };
    let header = |i: usize| {
        skip.checked_sub(1).and_then(|n| rows[n].get(i)).map_or(String::new(), |t| normalize(t))
    };
    let with_header =
        |words: &[&str]| (0..width).find(|i| words.iter().any(|p| header(*i).contains(p)));
    let date = (0..width).find(|i| is_date(&data[0][*i]))?;
    let balance = with_header(&["saldo", "balance"]).filter(|i| *i != date);
    let numeric = |i: usize| {
        let c = column(i);
        i != date && Some(i) != balance && !c.is_empty() && c.iter().all(|t| is_amount(t))
    };
    let with_numeric_header =
        |words: &[&str]| with_header(words).filter(|i| column(*i).iter().all(|t| is_amount(t)));
    let outflow = with_numeric_header(&["debito", "cargo", "retiro", "salida", "egreso"]);
    let inflow = with_numeric_header(&["credito", "abono", "deposito", "entrada", "ingreso"]);
    let amount = match (outflow, inflow) {
        (Some(outflow), Some(inflow)) if outflow != inflow => {
            AmountColumns::Split { outflow, inflow }
        }
        _ => {
            let column = with_numeric_header(&[
                "monto",
                "valor",
                "importe",
                "amount",
                "montant",
                "betrag",
                "сумма",
            ])
            .filter(|i| numeric(*i))
            .or_else(|| (0..width).find(|i| numeric(*i)))?;
            AmountColumns::Single { column, invert: false }
        }
    };
    let taken = |i: usize| {
        i == date
            || Some(i) == balance
            || match amount {
                AmountColumns::Single { column, .. } => i == column,
                AmountColumns::Split { outflow, inflow } => i == outflow || i == inflow,
            }
    };
    let description = with_header(&[
        "descrip",
        "concepto",
        "detalle",
        "comercio",
        "transacc",
        "libelle",
        "beschreibung",
        "описание",
    ])
    .filter(|i| !taken(*i))
    .or_else(|| {
        let length = |i: &usize| column(*i).iter().map(|t| t.len()).sum::<usize>();
        (0..width).filter(|i| !taken(*i)).max_by_key(length)
    });
    let amounts = match amount {
        AmountColumns::Single { column: i, .. } => column(i),
        AmountColumns::Split { outflow, inflow } => [column(outflow), column(inflow)].concat(),
    };
    Some(CsvOptions {
        separator: separator.to_string(),
        skip,
        date,
        description,
        amount,
        balance,
        date_format: detect_date(&column(date)).or_else(|| detect_date(&column(date)[..1]))?,
        decimal: detect_decimal(amounts),
    })
}

#[cfg(test)]
#[allow(clippy::inconsistent_digit_grouping)]
mod tests {
    use super::*;

    fn read(text: &str) -> ParsedCsv {
        interpret(text, infer(text).unwrap()).unwrap()
    }

    fn amounts(l: &ParsedCsv) -> Vec<i64> {
        l.rows.iter().map(|f| f.amount).collect()
    }

    #[test]
    fn infers_a_colombian_csv_with_a_preamble() {
        let l = read(
            "Cuenta;1234\n\nFecha;Oficina;Descripción;Valor;Saldo\n03/02/2027;12;Pago  light;-45.000,50;100.000\n25/02/2027;12;Payroll;1.000.000;1.100.000\nTotal;;;;\n",
        );
        assert_eq!(l.headers[2], "Descripción");
        assert_eq!(amounts(&l), [-45_000_50, 1_000_000_00]);
        assert_eq!(l.rows[0].description, "Pago light");
        assert_eq!(l.final_balance, Some(1_100_000_00));
        assert_eq!(l.ignored.len(), 1);
    }

    #[test]
    fn understands_debit_and_credit_columns() {
        let l = read(
            "\u{feff}Date,Details,Debit (débito),Credit (crédito)\n2027-02-20,\"Store, downtown\",\"1,234.50\",\n2027-02-03,Alice,,20.00\n",
        );
        assert_eq!(amounts(&l), [-1_234_50, 20_00]);
        assert_eq!(l.rows[0].description, "Store, downtown");
    }

    #[test]
    fn takes_the_balance_of_the_most_recent_row() {
        let l = read(
            "fecha,concepto,monto,saldo\n2027-02-20,a,-5.00,95.00\n2027-02-03,b,100.00,100.00\n",
        );
        assert_eq!(l.final_balance, Some(95_00));
    }

    #[test]
    fn does_not_make_up_columns() {
        assert!(infer("hello\nthis is not a table\n").is_none());
        assert!(infer("").is_none());
    }
}
