//! Exact reading of the amounts, dates and texts banks write.

use crate::money::MAX_AMOUNT;
use jiff::civil::Date;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "import/")]
pub enum Decimal {
    Comma,
    Dot,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "import/")]
pub enum DateFormat {
    /// Year, month, day.
    Ymd,
    /// Day, month, year.
    Dmy,
    /// Month, day, year.
    Mdy,
}

/// Lowercase text without accents, so that "cafe" finds "Café".
pub fn normalize(text: &str) -> String {
    text.to_lowercase()
        .chars()
        .map(|c| match c {
            'á' | 'à' | 'ä' | 'â' => 'a',
            'é' | 'è' | 'ë' | 'ê' => 'e',
            'í' | 'ì' | 'ï' | 'î' => 'i',
            'ó' | 'ò' | 'ö' | 'ô' => 'o',
            'ú' | 'ù' | 'ü' | 'û' => 'u',
            other => other,
        })
        .collect()
}

/// Text to cents without going through floating point. `None` if it is not an amount.
pub fn parse_amount(text: &str, decimal: Decimal) -> Option<i64> {
    let clean: String = text
        .chars()
        .filter(|c| !c.is_whitespace() && *c != '$')
        .map(|c| if matches!(c, '\u{2212}' | '\u{2013}') { '-' } else { c })
        .collect();
    let clean = clean.trim_start_matches("COP").trim_end_matches("COP");
    let (negative, figures) = if let Some(c) = clean.strip_prefix('(') {
        (true, c.strip_suffix(')')?)
    } else if let Some(c) = clean.strip_prefix('-').or_else(|| clean.strip_suffix('-')) {
        (true, c)
    } else {
        let unsigned = clean.strip_prefix('+').or_else(|| clean.strip_suffix('+'));
        (false, unsigned.unwrap_or(clean))
    };
    let (separator, thousands) = if decimal == Decimal::Comma { (',', '.') } else { ('.', ',') };
    let (integer, fraction) = figures.split_once(separator).unwrap_or((figures, ""));
    let mut groups = integer.split(thousands);
    let first = groups.next()?;
    let grouped = integer.contains(thousands);
    if grouped && (first.is_empty() || first.len() > 3 || groups.any(|g| g.len() != 3)) {
        return None;
    }
    let integer: String = integer.chars().filter(|c| *c != thousands).collect();
    if integer.is_empty() && fraction.is_empty() {
        return None;
    }
    // Some banks write four decimals; they are accepted only if no value is lost.
    let fraction = fraction.trim_end_matches('0');
    if fraction.len() > 2 {
        return None;
    }
    let digits = format!("{integer}{fraction:0<2}");
    if !digits.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let value: i64 = digits.parse().ok()?;
    (value <= MAX_AMOUNT).then_some(if negative { -value } else { value })
}

/// Infers the decimal separator of a column. Without clues, comma, as in Colombia.
pub fn detect_decimal<'a>(texts: impl IntoIterator<Item = &'a str>) -> Decimal {
    for t in texts {
        let (comma, dot) = (t.rfind(','), t.rfind('.'));
        match (comma, dot) {
            (Some(c), Some(p)) => return if c > p { Decimal::Comma } else { Decimal::Dot },
            (Some(i), None) | (None, Some(i)) => {
                let separator = if comma.is_some() { ',' } else { '.' };
                let figures = t[i + 1..].chars().filter(char::is_ascii_digit).count();
                let thousands_mark = t.matches(separator).count() > 1 || figures == 3;
                return if thousands_mark == (separator == '.') {
                    Decimal::Comma
                } else {
                    Decimal::Dot
                };
            }
            (None, None) => {}
        }
    }
    Decimal::Comma
}

pub fn parse_date(text: &str, format: DateFormat) -> Option<Date> {
    // The time, if present, is ignored.
    let text = text.trim().split([' ', 'T']).next()?;
    let compact = text.len() == 8 && text.bytes().all(|b| b.is_ascii_digit());
    let parts: Vec<&str> = if compact && format == DateFormat::Ymd {
        vec![&text[..4], &text[4..6], &text[6..]]
    } else if compact {
        vec![&text[..2], &text[2..4], &text[4..]]
    } else {
        text.split(['/', '-', '.']).collect()
    };
    let [a, b, c] = parts[..] else { return None };
    let (year, month, day) = match format {
        DateFormat::Ymd => (a, b, c),
        DateFormat::Dmy => (c, b, a),
        DateFormat::Mdy => (c, a, b),
    };
    let year: i16 = match year.len() {
        2 => 2000 + year.parse::<i16>().ok()?,
        4 => year.parse().ok()?,
        _ => return None,
    };
    Date::new(year, month.parse().ok()?, day.parse().ok()?).ok()
}

/// The first format that reads every date. When in doubt, day before month.
pub fn detect_date(texts: &[&str]) -> Option<DateFormat> {
    if texts.is_empty() {
        return None;
    }
    [DateFormat::Ymd, DateFormat::Dmy, DateFormat::Mdy]
        .into_iter()
        .find(|f| texts.iter().all(|t| parse_date(t, *f).is_some()))
}

/// Month number from its first three letters, in Spanish or English.
pub fn month(name: &str) -> Option<i8> {
    let n = normalize(name);
    let n = n.get(..3)?;
    let es = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"];
    let en = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"];
    let i = es.iter().zip(en).position(|(a, b)| *a == n || b == n)?;
    i8::try_from(i + 1).ok()
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    #[test]
    fn reads_amounts_the_way_banks_write_them() {
        for (text, decimal, expected) in [
            ("$ 1.234.567,89", Decimal::Comma, 1_234_567_89),
            ("-1,234.5", Decimal::Dot, -1_234_50),
            ("$-12,345.67", Decimal::Dot, -12_345_67),
            ("+$765,432.00", Decimal::Dot, 765_432_00),
            ("$ 0.01+", Decimal::Dot, 1),
            ("(45.000)", Decimal::Comma, -45_000_00),
            ("45.000-", Decimal::Comma, -45_000_00),
            ("\u{2212}$\u{a0}12", Decimal::Comma, -12_00),
            ("COP 700", Decimal::Comma, 700_00),
            ("1234.5000", Decimal::Dot, 1_234_50),
            ("0,00", Decimal::Comma, 0),
            (",5", Decimal::Comma, 50),
        ] {
            assert_eq!(parse_amount(text, decimal), Some(expected), "{text}");
        }
    }

    #[test]
    fn does_not_guess_doubtful_amounts() {
        // Reading "1234.56" with a decimal comma would multiply it by one hundred.
        for text in ["1234.56", "12.34", "", "$", "abc", "1,2,3", "1,234", "1.0000.000", "--5"] {
            assert_eq!(parse_amount(text, Decimal::Comma), None, "{text}");
        }
        assert_eq!(parse_amount("99999999999999999", Decimal::Comma), None);
    }

    #[test]
    fn infers_the_decimal_separator() {
        assert_eq!(detect_decimal(["1.234,50"]), Decimal::Comma);
        assert_eq!(detect_decimal(["1,234.50"]), Decimal::Dot);
        assert_eq!(detect_decimal(["500", "12.50"]), Decimal::Dot);
        assert_eq!(detect_decimal(["45.000"]), Decimal::Comma);
        assert_eq!(detect_decimal(["45,000"]), Decimal::Dot);
        assert_eq!(detect_decimal(["12,5"]), Decimal::Comma);
        assert_eq!(detect_decimal(["700"]), Decimal::Comma);
    }

    #[test]
    fn reads_dates_and_infers_their_order() {
        let f = |t: &str, o| parse_date(t, o);
        assert_eq!(f("23/12/2026 14:05", DateFormat::Dmy), Some(date(2026, 12, 23)));
        assert_eq!(f("20261223", DateFormat::Ymd), Some(date(2026, 12, 23)));
        assert_eq!(f("5-1-27", DateFormat::Dmy), Some(date(2027, 1, 5)));
        assert_eq!(f("31/02/2027", DateFormat::Dmy), None);
        assert_eq!(detect_date(&["2026-12-23"]), Some(DateFormat::Ymd));
        assert_eq!(detect_date(&["03/04/2027"]), Some(DateFormat::Dmy));
        assert_eq!(detect_date(&["03/04/2027", "03/25/2027"]), Some(DateFormat::Mdy));
        assert_eq!(detect_date(&["hola"]), None);
        assert_eq!(
            (month("SEPT"), month("Aug"), month("December"), month("xx")),
            (Some(9), Some(8), Some(12), None)
        );
    }
}
