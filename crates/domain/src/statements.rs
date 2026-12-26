//! Reads bank statements from the lines of text in their PDF.
//!
//! Every statement carries its final balance. Whatever the rows cannot explain is left in
//! `unexplained`, so an incomplete reading is never taken as good.

use crate::cards::CardNature;
use crate::money::rate::Rate;
use crate::text::{DateFormat, Decimal, month, normalize, parse_amount, parse_date};
use jiff::{ToSpan, civil::Date};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum Product {
    Nequi,
    NuAccount,
    NuCard,
    RappiCuenta,
    RappiCard,
    DaviviendaSavings,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export)]
pub struct Row {
    #[ts(type = "string")]
    pub date: Date,
    pub description: String,
    /// Signed the way it affects the account.
    pub amount: i64,
    /// Only in the rows of a card.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[ts(optional)]
    pub nature: Option<CardNature>,
}

/// What a card statement says besides its rows. It rules over anything calculated.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export)]
pub struct CardStatement {
    #[ts(type = "string")]
    pub from: Date,
    /// The last day it includes.
    #[ts(type = "string")]
    pub to: Date,
    #[ts(type = "string")]
    pub due: Date,
    pub minimum: i64,
    /// Negative if the balance is in favor.
    pub total: i64,
    /// The least that avoids late interest, if the bank offers it.
    pub alternative: Option<i64>,
    pub interest: i64,
    pub late_interest: i64,
    pub credit_limit: Option<i64>,
    pub last4: Option<String>,
    pub lines: Vec<CardLine>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export)]
pub struct CardLine {
    #[serde(flatten)]
    #[ts(flatten)]
    pub row: Row,
    /// First seen in this statement. Otherwise it is a purchase still being paid.
    pub is_new: bool,
    /// Capital charged in this cutoff and capital left for the next ones.
    pub billed: i64,
    pub remaining: i64,
    pub installment: u32,
    pub installments: u32,
    /// Monthly, as printed.
    pub monthly_rate: Option<Rate>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export)]
pub struct Statement {
    pub product: Product,
    #[ts(type = "string")]
    pub from: Date,
    #[ts(type = "string")]
    pub to: Date,
    /// Negative for a card: what is owed.
    pub final_balance: i64,
    /// Of a card, only those that are new in this statement.
    pub rows: Vec<Row>,
    /// Final balance the rows do not explain. Zero if the reading is complete.
    pub unexplained: i64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[ts(optional)]
    pub card: Option<CardStatement>,
}

impl Statement {
    pub fn opening_balance(&self) -> i64 {
        self.final_balance - self.unexplained - self.rows.iter().map(|f| f.amount).sum::<i64>()
    }
}

impl Product {
    pub fn code(self) -> &'static str {
        match self {
            Self::Nequi => "nequi",
            Self::NuAccount => "nu_account",
            Self::NuCard => "nu_card",
            Self::RappiCuenta => "rappi_cuenta",
            Self::RappiCard => "rappi_card",
            Self::DaviviendaSavings => "davivienda_savings",
        }
    }

    /// The product an account name seems to refer to.
    pub fn by_name(name: &str) -> Option<Self> {
        let n = normalize(name);
        let has = |word: &str| n.split(|c: char| !c.is_alphanumeric()).any(|p| p == word);
        if n.contains("cdt") {
            None
        } else if n.contains("rappicard") {
            Some(Self::RappiCard)
        } else if n.contains("rappicuenta") {
            Some(Self::RappiCuenta)
        } else if n.contains("nequi") {
            Some(Self::Nequi)
        } else if n.contains("davivienda") {
            Some(Self::DaviviendaSavings)
        } else if has("nu") && (has("tarjeta") || has("credito")) {
            Some(Self::NuCard)
        } else if has("nu") && (has("cuenta") || has("ahorros")) {
            Some(Self::NuAccount)
        } else {
            None
        }
    }
}

/// Sorts the statements of a product and keeps one per period: the most complete.
pub fn sort(mut statements: Vec<Statement>) -> Vec<Statement> {
    statements.sort_by_key(|e| (e.from, e.unexplained != 0, std::cmp::Reverse(e.to)));
    statements.dedup_by_key(|e| e.from);
    statements
}

/// Periods with a missing statement in between: one balance does not carry into the next.
pub fn gaps(statements: &[Statement]) -> Vec<(Date, Date)> {
    statements
        .windows(2)
        .filter(|p| !p[1].rows.is_empty() && p[0].final_balance != p[1].opening_balance())
        .map(|p| (p[0].to, p[1].from))
        .collect()
}

/// `None` if the text is not a known statement.
pub fn read(lines: &[String]) -> Option<Statement> {
    // "$ 0.01" and "$0.01" read the same.
    let lines: Vec<String> = lines.iter().map(|l| l.trim().replace("$ ", "$")).collect();
    let d = Document { normalized: lines.iter().map(|l| normalize(l)).collect(), lines };
    if d.has("tarjeta de credito") && d.has("rappi") {
        rappicard(&d)
    } else if d.has("fecha de corte") && d.has("cupo definido") {
        nu_card(&d)
    } else if d.has("cuenta nu") && d.has("final del mes") {
        nu_account(&d)
    } else if d.has("rappicuenta") {
        rappicuenta(&d)
    } else if d.has("nequi") {
        nequi(&d)
    } else if d.has("davivienda") && d.has("informe del mes") {
        davivienda(&d)
    } else {
        None
    }
}

struct Document {
    lines: Vec<String>,
    normalized: Vec<String>,
}

impl Document {
    fn has(&self, text: &str) -> bool {
        self.normalized.iter().any(|l| l.contains(text))
    }

    /// The amount that follows a label: on its line or, failing that, on the next two.
    fn amount(&self, label: &str, decimal: Decimal) -> Option<i64> {
        let places = || {
            self.normalized
                .iter()
                .enumerate()
                .filter_map(|(i, l)| l.find(label).map(|p| (i, &l[p + label.len()..])))
        };
        let first = |t: &str| amounts(t).next().and_then(|m| parse_amount(m, decimal));
        places().find_map(|(_, rest)| first(rest)).or_else(|| {
            places().find_map(|(i, _)| {
                self.normalized.iter().skip(i + 1).take(2).find_map(|l| first(l))
            })
        })
    }
}

fn amounts(line: &str) -> impl Iterator<Item = &str> {
    line.split_whitespace().filter(|t| t.contains('$') && t.contains(|c: char| c.is_ascii_digit()))
}

/// Strips the last `n` amounts from the end of the line and returns the remaining text and the amounts.
fn split_amounts(line: &str, n: usize, decimal: Decimal) -> Option<(&str, Vec<i64>)> {
    let mut rest = line.trim_end();
    let mut values = vec![];
    for _ in 0..n {
        let cutoff = rest.rfind(char::is_whitespace).map_or(0, |i| i + 1);
        let text = &rest[cutoff..];
        if !text.contains('$') {
            return None;
        }
        values.insert(0, parse_amount(text, decimal)?);
        rest = rest[..cutoff].trim_end();
    }
    Some((rest, values))
}

/// Splits the first `n` words from the rest of the line.
fn first_words(line: &str, n: usize) -> Option<(Vec<&str>, &str)> {
    let mut rest = line;
    let mut words = vec![];
    for _ in 0..n {
        let (p, r) = rest.split_once(' ').unwrap_or((rest, ""));
        if p.is_empty() {
            return None;
        }
        words.push(p);
        rest = r.trim_start();
    }
    Some((words, rest))
}

/// The dates in a line written like "31 jul 2026", in order.
fn month_dates(line: &str) -> Vec<Date> {
    let p: Vec<&str> = line.split_whitespace().collect();
    p.windows(3)
        .filter_map(|v| Date::new(v[2].parse().ok()?, month(v[1])?, v[0].parse().ok()?).ok())
        .collect()
}

fn build(
    product: Product,
    (from, to): (Date, Date),
    (initial, final_balance): (i64, i64),
    rows: Vec<Row>,
) -> Statement {
    let unexplained = final_balance - initial - rows.iter().map(|f| f.amount).sum::<i64>();
    Statement { product, from, to, final_balance, rows, unexplained, card: None }
}

fn row(date: Date, description: &str, amount: i64) -> Row {
    Row { date, description: description.trim().to_owned(), amount, nature: None }
}

fn nequi(d: &Document) -> Option<Statement> {
    let period = d.normalized.iter().find_map(|l| {
        let dates: Vec<Date> = l
            .split_whitespace()
            .filter(|t| t.len() == 10)
            .filter_map(|t| parse_date(t, DateFormat::Ymd))
            .collect();
        (dates.len() == 2).then(|| (dates[0], dates[1]))
    })?;
    let balances =
        (d.amount("saldo anterior", Decimal::Dot)?, d.amount("saldo actual", Decimal::Dot)?);
    let rows = d
        .lines
        .iter()
        .filter_map(|l| {
            let (text, m) = split_amounts(l, 2, Decimal::Dot)?;
            let (p, description) = first_words(text, 1)?;
            Some(row(parse_date(p[0], DateFormat::Dmy)?, description, m[0]))
        })
        .collect();
    Some(build(Product::Nequi, period, balances, rows))
}

fn nu_account(d: &Document) -> Option<Statement> {
    // "... 01 - 31 JUL 2026"
    let period = d.normalized.iter().find_map(|l| {
        let p: Vec<&str> = l.split_whitespace().collect();
        p.windows(5).find_map(|v| {
            let (year, m) = (v[4].parse().ok()?, month(v[3])?);
            let day = |t: &str| Date::new(year, m, t.parse().ok()?).ok();
            if v[1] == "-" { Some((day(v[0])?, day(v[2])?)) } else { None }
        })
    })?;
    let (from, to) = period;
    let balances =
        (d.amount("inicio del mes", Decimal::Comma)?, d.amount("final del mes", Decimal::Comma)?);
    let mut rows: Vec<Row> = d
        .lines
        .iter()
        .filter_map(|l| {
            let (text, m) = split_amounts(l, 1, Decimal::Comma)?;
            let (p, description) = first_words(text, 2)?;
            let (day, m2) = (p[0].parse().ok()?, month(p[1])?);
            // The January statement may include transactions from December 31.
            let year = if m2 > to.month() { from.year() - 1 } else { from.year() };
            Some(row(Date::new(year, m2, day).ok()?, description, m[0]))
        })
        .collect();
    for (label, name) in [
        ("rendimiento total de tu cuenta", "Rendimientos"),
        ("impuesto del 4x1000", "Impuesto del 4x1000"),
        ("costos por retiro", "Costos por retiro"),
        ("retencion en la fuente", "Retención en la fuente"),
    ] {
        if let Some(m) = d.amount(label, Decimal::Comma).filter(|m| *m != 0) {
            // The last three are charges, even if the statement omits the sign.
            let m = if name == "Rendimientos" { m } else { -m.abs() };
            rows.push(row(to, name, m));
        }
    }
    Some(build(Product::NuAccount, period, balances, rows))
}

fn rappicuenta(d: &Document) -> Option<Statement> {
    // "Extracto de cuenta generado el 01 de Agosto de 2026": the period does not carry the year.
    let generated = d.normalized.iter().find_map(|l| {
        let rest = l.split_once("generado el ")?.1.replace(" de ", " ");
        month_dates(&rest).first().copied()
    })?;
    let period = d.normalized.iter().find_map(|l| {
        let p: Vec<&str> = l.split_whitespace().collect();
        p.windows(5).find_map(|v| {
            if v[2] != "-" {
                return None;
            }
            let date = |day: &str, m: &str| {
                let m = month(m)?;
                let year = generated.year() - i16::from(m > generated.month());
                Date::new(year, m, day.parse().ok()?).ok()
            };
            Some((date(v[0], v[1])?, date(v[3], v[4])?))
        })
    })?;
    // Since November 2026 it is split into available, pockets and vaults, and "total" adds them up.
    let last =
        d.amount("saldo final", Decimal::Dot).or_else(|| d.amount("saldo total", Decimal::Dot));
    let balances = (d.amount("saldo anterior", Decimal::Dot)?, last?);
    let rows = d
        .lines
        .iter()
        .filter_map(|l| {
            let (text, m) = split_amounts(l, 1, Decimal::Dot)?;
            let (p, description) = first_words(text, 3)?;
            Some(row(*month_dates(&p.join(" ")).first()?, description, m[0]))
        })
        .collect();
    Some(build(Product::RappiCuenta, period, balances, rows))
}

fn davivienda(d: &Document) -> Option<Statement> {
    // "INFORME DEL MES:AGOSTO /2026"
    let from = d.normalized.iter().find_map(|l| {
        let (name, year) = l.split_once("informe del mes:")?.1.split_once('/')?;
        Date::new(year.trim().get(..4)?.parse().ok()?, month(name.trim())?, 1).ok()
    })?;
    let balances =
        (d.amount("saldo anterior", Decimal::Dot)?, d.amount("nuevo saldo", Decimal::Dot)?);
    let rows = d
        .lines
        .iter()
        .filter_map(|l| {
            // "02 08 $0.01+ 0001 Rendimientos Financieros"
            let (p, description) = first_words(l, 4)?;
            let date = Date::new(from.year(), p[1].parse().ok()?, p[0].parse().ok()?).ok()?;
            let amount = parse_amount(p[2].contains('$').then_some(p[2])?, Decimal::Dot)?;
            Some(row(date, description, amount))
        })
        .collect();
    Some(build(Product::DaviviendaSavings, (from, from.last_of_month()), balances, rows))
}

/// A card statement from its lines. `opening` is unknown when the bank does not print it.
fn build_card(product: Product, opening: Option<i64>, card: CardStatement) -> Statement {
    let rows: Vec<Row> = card.lines.iter().filter(|l| l.is_new).map(|l| l.row.clone()).collect();
    let explained = opening.unwrap_or_default() + rows.iter().map(|f| f.amount).sum::<i64>();
    let unexplained = if opening.is_some() { -card.total - explained } else { 0 };
    Statement {
        product,
        from: card.from,
        to: card.to,
        final_balance: -card.total,
        rows,
        unexplained,
        card: Some(card),
    }
}

/// Interest and charges the bank adds at the cutoff, outside the list of purchases.
fn cost(to: Date, name: &str, amount: i64, nature: CardNature) -> Option<CardLine> {
    let row = Row { nature: Some(nature), ..row(to, name, -amount) };
    (amount > 0).then(|| single(row, amount))
}

fn single(row: Row, billed: i64) -> CardLine {
    CardLine {
        row,
        is_new: true,
        billed,
        remaining: 0,
        installment: 1,
        installments: 1,
        monthly_rate: None,
    }
}

/// "3 de 12", as separate words.
fn installment_of(words: &[&str]) -> Option<(u32, u32)> {
    words.windows(3).find_map(|v| {
        (v[1] == "de").then_some(())?;
        Some((v[0].parse().ok()?, v[2].parse().ok()?))
    })
}

fn rappicard(d: &Document) -> Option<Statement> {
    let dates = |label: &str| {
        let read = |l: &String| Some(month_dates(l.split_once(label)?.1));
        d.normalized.iter().filter_map(read).find(|f| !f.is_empty())
    };
    let start = dates("desde ")?;
    let (from, to) = (start[0], dates("hasta ")?[0]);
    let total = d.amount("pago total", Decimal::Comma)?;
    // "Intereses corrientes $..." and not "Intereses corrientes del mes $...".
    let exact = |label: &str| {
        let amount = |l: &String| parse_amount(l.strip_prefix(label)?.trim(), Decimal::Comma);
        d.normalized.iter().find_map(amount)
    };
    let interest = exact("+ intereses corrientes ").unwrap_or_default();
    let late_interest = exact("+ intereses de mora ").unwrap_or_default();
    let mut lines: Vec<CardLine> =
        (0..d.lines.len()).filter_map(|i| rappicard_line(d, i, from)).collect();
    if let Some(month) = exact("+ consumos del mes ") {
        claim_late_purchases(&mut lines, month);
    }
    lines.extend(cost(to, "Intereses corrientes", interest, CardNature::Interest));
    lines.extend(cost(to, "Intereses de mora", late_interest, CardNature::LateInterest));
    let alternative = d.normalized.iter().position(|l| l.contains("pago alternativo*"));
    let alternative = alternative.and_then(|i| {
        // The figure comes alone, a few lines below its label.
        let alone = |l: &String| (!l.contains(' ')).then(|| parse_amount(l, Decimal::Comma))?;
        d.normalized[i..].iter().take(5).find_map(alone)
    });
    let last4 = ["numero de tarjeta fisica ", "numero de tarjeta virtual "].iter().find_map(|t| {
        let number = d.normalized.iter().find_map(|l| l.strip_prefix(t))?;
        is_last4(number).then(|| number.to_owned())
    });
    let card = CardStatement {
        from,
        to,
        due: *start.get(1)?,
        minimum: exact("pago minimo ")?,
        total,
        alternative,
        interest,
        late_interest,
        credit_limit: d.amount("cupo total:", Decimal::Comma),
        last4,
        lines,
    };
    Some(build_card(Product::RappiCard, exact("saldo periodo anterior ").map(|debt| -debt), card))
}

fn is_last4(text: &str) -> bool {
    text.len() == 4 && text.bytes().all(|b| b.is_ascii_digit())
}

/// "Virtual 2027-03-05 TIENDA $90.000,00 $30.000,00 1 de 3 $60.000,00 1,9000% 25,34%"
fn rappicard_line(d: &Document, i: usize, from: Date) -> Option<CardLine> {
    let words: Vec<&str> = d.lines[i].split_whitespace().collect();
    if !matches!(normalize(words.first()?).as_str(), "virtual" | "fisica" | "-") {
        return None;
    }
    let date = parse_date(words.get(1)?, DateFormat::Ymd)?;
    let at = words.iter().position(|p| p.contains('$'))?;
    let amount = parse_amount(words[at], Decimal::Comma)?;
    let mut description = words[2..at].join(" ");
    if description.is_empty() {
        // A long name is split between the line above and the one below.
        let near = |j: Option<usize>| j.and_then(|j| d.lines.get(j)).map_or("", String::as_str);
        description = format!("{} {}", near(i.checked_sub(1)), near(Some(i + 1)));
    }
    let rest = &words[at + 1..];
    let text = normalize(&description);
    let has = |list: &[&str]| list.iter().any(|p| text.contains(p));
    let nature = match amount < 0 {
        true if has(&["devolucion", "reverso", "ajuste"]) => CardNature::Refund,
        true => CardNature::Payment,
        false if has(&["comision", "4 x 1000", "4x1000", "cuota de manejo"]) => CardNature::Fee,
        false if has(&["avance"]) => CardNature::Advance,
        false => CardNature::Purchase,
    };
    let (installment, installments) = installment_of(rest).unwrap_or((1, 1));
    let row = Row { nature: Some(nature), ..row(date, &description, -amount) };
    let money: Vec<i64> = rest
        .iter()
        .filter(|p| p.contains('$'))
        .filter_map(|p| parse_amount(p, Decimal::Comma))
        .collect();
    Some(CardLine {
        is_new: date >= from || !matches!(nature, CardNature::Purchase | CardNature::Advance),
        billed: money.first().copied().unwrap_or_default(),
        remaining: money.get(1).copied().unwrap_or_default(),
        installment,
        installments,
        monthly_rate: rest.iter().find_map(|p| p.strip_suffix('%').and_then(Rate::parse)),
        row,
    })
}

/// A purchase from the end of a period can reach the bank in the next one. It is recognized
/// because without it the purchases of the month do not add up.
fn claim_late_purchases(lines: &mut [CardLine], month: i64) {
    let is_purchase = |l: &CardLine| l.row.nature == Some(CardNature::Purchase);
    let listed: i64 =
        lines.iter().filter(|l| l.is_new && is_purchase(l)).map(|l| -l.row.amount).sum();
    let earlier: Vec<usize> = (0..lines.len()).filter(|i| !lines[*i].is_new).collect();
    let missing = month - listed;
    if missing <= 0 || earlier.len() > 16 {
        return;
    }
    // The fewest purchases that add up to exactly what is missing.
    let chosen = (1_u32..1 << earlier.len())
        .filter(|set| {
            let within = |(n, _): &(usize, &usize)| set >> n & 1 == 1;
            let total: i64 =
                earlier.iter().enumerate().filter(within).map(|(_, i)| -lines[*i].row.amount).sum();
            total == missing
        })
        .min_by_key(|set| set.count_ones());
    for (n, i) in earlier.iter().enumerate() {
        if chosen.is_some_and(|set| set >> n & 1 == 1) {
            lines[*i].is_new = true;
        }
    }
}

fn nu_card(d: &Document) -> Option<Statement> {
    // A single line holds the due date, the cutoff date and the period.
    let (line, dates) =
        d.normalized.iter().map(|l| (l, month_dates(l))).find(|(_, f)| f.len() >= 2)?;
    let to = dates[1].checked_sub(1.day()).ok()?;
    // "21 AGO 2027 - 19 SEP" or "21 MAY - 19 JUN 2027".
    let start = line.split_once(" - ").and_then(|(before, _)| {
        let p: Vec<&str> = before.split_whitespace().collect();
        let p = if p.last()?.len() == 4 { &p[..p.len() - 1] } else { &p[..] };
        let (day, m) = (p.get(p.len().checked_sub(2)?)?.parse().ok()?, month(p.last()?)?);
        Date::new(to.year() - i16::from(m > to.month()), m, day).ok()
    });
    let from = start.or_else(|| dates[1].checked_sub(1.month()).ok()).filter(|f| *f < to)?;
    let total = d
        .normalized
        .iter()
        .filter(|l| l.contains("pago hasta el") || l.contains("deuda total hasta"))
        .find_map(|l| amounts(l).next().and_then(|m| parse_amount(m, Decimal::Comma)))?;
    let summary = |label| d.amount(label, Decimal::Comma).unwrap_or_default();
    let interest = summary("intereses +");
    let mut lines: Vec<CardLine> =
        (0..d.lines.len()).filter_map(|i| nu_card_line(d, i, from, to)).collect();
    lines.extend(cost(to, "Intereses", interest, CardNature::Interest));
    for (label, name) in [
        ("comisiones de avances +", "Comisiones de avances"),
        ("comisiones por servicio +", "Comisiones por servicio"),
        ("cargos por conversion +", "Cargos por conversión"),
    ] {
        lines.extend(cost(to, name, summary(label), CardNature::Fee));
    }
    // The limit is next to its label or on the line below, after another label.
    let limit = d.normalized.iter().position(|l| l.contains("cupo definido")).and_then(|i| {
        let rest = d.normalized[i].split_once("cupo definido")?.1.trim();
        let place = if rest.starts_with('$') { rest } else { d.normalized.get(i + 1)? };
        parse_amount(amounts(place).next()?, Decimal::Comma)
    });
    let last4 = d.normalized.iter().find_map(|l| {
        l.split_once('•')?.1.split_whitespace().find(|p| is_last4(p)).map(str::to_owned)
    });
    let card = CardStatement {
        from,
        to,
        due: dates[0],
        minimum: d.amount("pago minimo", Decimal::Comma)?,
        total,
        alternative: None,
        interest,
        late_interest: 0,
        credit_limit: limit,
        last4,
        lines,
    };
    Some(build_card(Product::NuCard, None, card))
}

/// "27 ABR Tienda $90.000,00 1 de 3 $30.000,00 2.10% $0,00 $30.000,00 $60.000,00". The year and
/// the rest of the name may come on the lines below.
fn nu_card_line(d: &Document, i: usize, from: Date, to: Date) -> Option<CardLine> {
    let start = |i: usize| {
        let words: Vec<&str> = d.lines.get(i)?.split_whitespace().collect();
        let day: i8 = words.first()?.parse().ok()?;
        let m = month(words.get(1)?).filter(|_| words[1].len() == 3)?;
        let at = words.iter().position(|p| p.contains('$'))?;
        Some((day, m, words, at))
    };
    let (day, m, words, at) = start(i)?;
    let year = |t: &str| t.parse::<i16>().ok().filter(|_| t.len() == 4 && t.starts_with("20"));
    let mut own_year = words.get(2).and_then(|t| year(t));
    let mut name: Vec<&str> = words[2 + usize::from(own_year.is_some())..at]
        .iter()
        .filter(|p| **p != "-")
        .copied()
        .collect();
    for j in i + 1..(i + 4).min(d.lines.len()) {
        if start(j).is_some() || d.normalized[j].starts_with("pago minimo") {
            break;
        }
        let mut more: Vec<&str> = d.lines[j].split_whitespace().collect();
        if let Some(y) = more.first().and_then(|t| year(t)) {
            own_year = own_year.or(Some(y));
            more.remove(0);
        }
        // What follows the arrow breaks down a payment or a charge.
        let arrow = more.iter().position(|p| *p == "↪").unwrap_or(more.len());
        name.extend(&more[..arrow]);
        if arrow < more.len() && own_year.is_some() {
            break;
        }
    }
    let year = own_year.unwrap_or(to.year() - i16::from(m > to.month()));
    let date = Date::new(year, m, day).ok()?;
    let description = name.join(" ");
    let figures: Vec<i64> = words[at..]
        .iter()
        .filter(|p| p.contains('$'))
        .filter_map(|p| parse_amount(p, Decimal::Comma))
        .collect();
    let amount = *figures.first()?;
    let text = normalize(&description);
    let monthly_rate = words[at..].iter().find_map(|p| p.strip_suffix('%').and_then(Rate::parse));
    let printed = installment_of(&words[at..]);
    // With a rate but no installments, it is a purchase already paid that still owed interest.
    let paid_off = printed.is_none() && monthly_rate.is_some();
    let Some((installment, installments)) = printed.or(paid_off.then_some((1, 1))) else {
        let nature = if text.contains("pago") && !text.contains("devolucion") {
            CardNature::Payment
        } else {
            CardNature::Refund
        };
        let row = Row { nature: Some(nature), ..row(date, &description, amount.abs()) };
        return Some(single(row, 0));
    };
    let nature = if text.contains("avance") { CardNature::Advance } else { CardNature::Purchase };
    Some(CardLine {
        row: Row { nature: Some(nature), ..row(date, &description, -amount) },
        is_new: date >= from || (installment == 1 && !paid_off),
        billed: *figures.get(1)?,
        remaining: *figures.last()?,
        installment,
        installments,
        monthly_rate,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    /// Made-up texts shaped like the real statements.
    fn of(text: &str) -> Statement {
        read(&text.lines().map(str::to_owned).collect::<Vec<_>>()).unwrap()
    }

    #[test]
    fn reads_a_nequi_statement() {
        let e = of("NEQUI S.A. Compañía de Financiamiento
Estado de depósito de bajo monto para el período de: 2027/02/01 a 2027/02/28
Saldo anterior $1,000.04 Saldo promedio $40,000.02
Saldo actual $31,000.04 Retefuente $0.00
Fecha del movimiento Descripción Valor Saldo
20/02/2027 RECIBI DE ALICE $50,000.00 $31,000.04
05/02/2027 PAGO CREDITO $-20,000.00 $-18,999.96");
        assert_eq!((e.product, e.to), (Product::Nequi, date(2027, 2, 28)));
        assert_eq!((e.final_balance, e.unexplained), (31_000_04, 0));
        assert_eq!(e.rows[1], row(date(2027, 2, 5), "PAGO CREDITO", -20_000_00));
    }

    #[test]
    fn reads_nu_with_a_transaction_from_the_previous_year() {
        let e = of("Nu Placa Número de Cuenta Período
ABC123 111 01 - 31 ENE 2027
Tu dinero al inicio del mes $100.000,50
Dinero en tu Cuenta Nu
Impuesto del 4x1000 $40,00
Costos por retiro $0,00
Tu dinero a final del mes $90.162,50
31 dic Enviaste a Bob -$10.000,00
02 ene Recibiste de Alice +$200,00
Rendimiento total de tu cuenta +$2,00");
        assert_eq!(e.rows[0].date, date(2026, 12, 31));
        assert_eq!(e.rows.len(), 4);
        assert_eq!((e.final_balance, e.unexplained), (90_162_50, 0));
    }

    #[test]
    fn warns_when_rows_do_not_explain_the_balance() {
        let e = of("Dinero en tu Cuenta Nu 01 - 31 MAR 2027
Tu dinero al inicio del mes $0,00
Tu dinero a final del mes $500,00
02 mar Recibiste de Alice +$200,00");
        assert_eq!(e.unexplained, 300_00);
    }

    #[test]
    fn infers_the_year_of_a_rappicuenta_statement() {
        let e = of("1 DIC - 30 DIC (30 días)
Extracto de cuenta generado el 01 de Enero de 2027
Extracto de tu RappiCuenta
Titular Saldo anterior $1,000.00
Saldo final $3,990.00
14 Dic 2026 Depósito desde llave +$3,000.00
14 Dic 2026 Impuesto GMF (4X1000) -$10.00");
        assert_eq!((e.from, e.to), (date(2026, 12, 1), date(2026, 12, 30)));
        assert_eq!((e.rows.len(), e.unexplained), (2, 0));
    }

    #[test]
    fn reads_a_rappicuenta_statement_with_vaults() {
        let e = of("01 Nov - 30 Nov (30 días)
Extracto de tu RappiCuenta
Extracto de cuenta generado el 01 de Diciembre de 2027
Saldo anterior $9,000.00
Saldo al final del período
Saldo disponible +$10.50
Saldo en bolsillos +$1,000.00
Saldo en bóvedas +$8,000.00
Saldo total +$9,010.50
30 Nov. 2027 Intereses ganados +$10.50");
        assert_eq!((e.from, e.to), (date(2027, 11, 1), date(2027, 11, 30)));
        assert_eq!((e.final_balance, e.unexplained), (9_010_50, 0));
        assert_eq!(e.rows, [row(date(2027, 11, 30), "Intereses ganados", 10_50)]);
    }

    #[test]
    fn reads_davivienda() {
        let e = of("INFORME DEL MES:FEBRERO /2028
Saldo Anterior $0.50
Nuevo Saldo $0.47
02 02 $ 0.01+ 0001 Rendimientos Financieros OFICINA
03 02 $ 0.04- 0002 Retiro
Banco Davivienda S.A");
        assert_eq!((e.to, e.unexplained), (date(2028, 2, 29), 0));
        assert_eq!(e.rows[0].description, "Rendimientos Financieros OFICINA");
    }

    /// Three purchases, one of them from the day before the period, and a payment.
    const RAPPICARD: &str = "Extracto de tarjeta de crédito
Número de tarjeta Virtual 1111
Número de tarjeta Física 2222
Pago mínimo
Pago alternativo*
Desde 31 jul 2027 10 sept 2027
$
30.150,00
Hasta 28 ago 2027 * Puedes hacer east pago desde tu aplicación de Rappi
Cupo total: $2.500.000,00
Pago total
$
161.500,00
Saldo periodo anterior $100.000,00
+ Consumos del mes $160.000,00
+ Intereses corrientes $1.500,00
+ Intereses corrientes del mes $500,00
+ Intereses de mora $0,00
Pago total $161.500,00
Pago mínimo $100.500,00
Virtual 2027-07-20 OLD STORE $80.000,00 $0,00 N/A $0,00 0,0000% 0,00%
Virtual 2027-07-30 MUSIC $10.000,00 $0,00 N/A $0,00 0,0000% 0,00%
- 2027-08-02 PAGOS POR PSE $-104.000,00 N/A N/A N/A 0% 0,00%
COMISION PAGO TARJETA
- 2027-08-02 $4.000,00 $4.000,00 N/A $0,00 0% 0,00%
DEBITO
Virtual 2027-08-05 FURNITURE $90.000,00 $30.000,00 1 de 3 $61.000,00 1,9000% 25,34%
Fisica 2027-08-09 MERCADO $60.000,00 $60.000,00 1 de 1 $0,00 0,0000% 0,00%
app de Rappi";

    #[test]
    fn reads_the_rows_of_a_rappicard_statement() {
        let e = of(RAPPICARD);
        assert_eq!((e.from, e.to), (date(2027, 7, 31), date(2027, 8, 28)));
        assert_eq!((e.final_balance, e.unexplained), (-161_500_00, 0));
        let c = e.card.unwrap();
        assert_eq!((c.due, c.minimum, c.total), (date(2027, 9, 10), 100_500_00, 161_500_00));
        assert_eq!((c.alternative, c.credit_limit), (Some(30_150_00), Some(2_500_000_00)));
        assert_eq!((c.interest, c.late_interest, c.last4.as_deref()), (1_500_00, 0, Some("2222")));
        let natures: Vec<_> = e.rows.iter().map(|r| (r.nature.unwrap(), r.amount)).collect();
        assert_eq!(
            natures,
            [
                // It was missing from the purchases of the month: it reached the bank late.
                (CardNature::Purchase, -10_000_00),
                (CardNature::Payment, 104_000_00),
                (CardNature::Fee, -4_000_00),
                (CardNature::Purchase, -90_000_00),
                (CardNature::Purchase, -60_000_00),
                (CardNature::Interest, -1_500_00),
            ]
        );
        assert_eq!(e.rows[2].description, "COMISION PAGO TARJETA DEBITO");
        let old = &c.lines[0];
        assert!(!old.is_new && old.row.description == "OLD STORE");
        let deferred = c.lines.iter().find(|l| l.row.description == "FURNITURE").unwrap();
        assert_eq!((deferred.installment, deferred.installments), (1, 3));
        assert_eq!((deferred.billed, deferred.remaining), (30_000_00, 61_000_00));
        assert_eq!(deferred.monthly_rate.unwrap().to_string(), "1.9");
    }

    #[test]
    fn a_card_reading_that_does_not_add_up_says_so() {
        let e = of(&RAPPICARD.replace("Fisica 2027-08-09 MERCADO", "Fisica ilegible"));
        // Not even the late purchase can be told apart any more: both stay unexplained.
        assert_eq!(e.unexplained, -70_000_00);
    }

    const NU_CARD: &str = "Made-up street • • • • 3333 • • • • 4444
Fecha límite de pago Fecha de corte Periodo facturado
13 OCT 2027 20 SEP 2027 21 AGO 2027 - 19 SEP
Tu cupo definido $8.000.000,00 Intereses + $2.500,00
Comisiones de avances + $0,00
Cargos por conversión + $900,00
PAGO MÍNIMO $253.400,00
DEUDA TOTAL HASTA EL 19 SEPTIEMBRE $353.400,00
12 SEP 2027 Example.Net* $150.000,00 1 de 1 $150.000,00 2.00% $0,00 $150.000,00 $0,00
Games
28 AGO Pago $90.000,00 $0,00 $0,00
↪ A capital $88.000,00
2027 ↪ A intereses $2.000,00
↪ A cargos y comisiones $0,00
25 AGO Devolución - $20.000,00 -$20.000,00 $0,00
2027 Store
27 JUN Store $300.000,00 3 de 5 $100.000,00 2.10% $2.500,00 $102.500,00 $100.000,00
2027 Corner
Pago mínimo
$253.400,00";

    #[test]
    fn reads_the_rows_of_a_nu_card_statement() {
        let e = of(NU_CARD);
        assert_eq!((e.from, e.to), (date(2027, 8, 21), date(2027, 9, 19)));
        let rows: Vec<_> =
            e.rows.iter().map(|r| (r.date, r.description.as_str(), r.amount)).collect();
        assert_eq!(
            rows,
            [
                (date(2027, 9, 12), "Example.Net* Games", -150_000_00),
                (date(2027, 8, 28), "Pago", 90_000_00),
                (date(2027, 8, 25), "Devolución Store", 20_000_00),
                (date(2027, 9, 19), "Intereses", -2_500_00),
                (date(2027, 9, 19), "Cargos por conversión", -900_00),
            ]
        );
        assert_eq!(e.rows[2].nature, Some(CardNature::Refund));
        // Nu does not print the previous balance: it follows from the rows.
        assert_eq!((e.unexplained, e.opening_balance()), (0, -310_000_00));
        let c = e.card.unwrap();
        assert_eq!((c.due, c.minimum, c.total), (date(2027, 10, 13), 253_400_00, 353_400_00));
        assert_eq!((c.credit_limit, c.last4.as_deref()), (Some(8_000_000_00), Some("3333")));
        let old = c.lines.iter().find(|l| !l.is_new).unwrap();
        assert_eq!((old.row.date, old.installment), (date(2027, 6, 27), 3));
        assert_eq!((old.billed, old.remaining), (100_000_00, 100_000_00));
    }

    #[test]
    fn a_nu_purchase_already_paid_is_not_a_payment() {
        // Its last interest is charged one statement after its last installment.
        let paid = "30 JUN Shop $400.000,00 $0,00 1.97% $400,00 $400,00 $0,00\n2027 Corner\n";
        let before = of(NU_CARD);
        let e = of(&NU_CARD.replace("27 JUN Store", &format!("{paid}27 JUN Store")));
        assert_eq!(e.rows, before.rows);
        assert_eq!(e.opening_balance(), before.opening_balance());
        let lines = e.card.unwrap().lines;
        let l = lines.iter().find(|l| l.row.description == "Shop Corner").unwrap();
        assert_eq!((l.row.nature, l.row.amount), (Some(CardNature::Purchase), -400_000_00));
        assert_eq!((l.is_new, l.billed, l.remaining), (false, 0, 0));
    }

    #[test]
    fn reads_the_older_nu_card_layout() {
        let e = of("Fecha límite de pago Fecha de corte Periodo facturado
10 FEB 2027 20 ENE 2027 21 DIC - 19 ENE 2027
Tu cupo definido Intereses + $0,00
$5.000.000,00
PAGO MÍNIMO $40.000,00
PAGO HASTA EL 19 ENERO 2027 $40.000,00
28 DIC Gracias por tu $70.000,00 $0,00 $0,00
2026 pago ↪ A capital $70.000,00
27 DIC Store $40.000,00 1 de 1 $40.000,00 2.10% $0,00 $40.000,00 $0,00
2026 Corner");
        assert_eq!((e.from, e.to), (date(2026, 12, 21), date(2027, 1, 19)));
        assert_eq!(e.card.unwrap().credit_limit, Some(5_000_000_00));
        assert_eq!(e.rows[0].description, "Gracias por tu pago");
        assert_eq!(
            (e.rows[0].nature, e.rows[0].date),
            (Some(CardNature::Payment), date(2026, 12, 28))
        );
        assert_eq!((e.rows[1].amount, e.rows[1].date), (-40_000_00, date(2026, 12, 27)));
    }

    #[test]
    fn keeps_one_statement_per_period_and_detects_gaps() {
        let e = |month: i8, initial: i64, amount: i64, unexplained: i64| Statement {
            product: Product::Nequi,
            from: date(2027, month, 1),
            to: date(2027, month, 1).last_of_month(),
            final_balance: initial + amount + unexplained,
            rows: vec![row(date(2027, month, 2), "x", amount)],
            unexplained,
            card: None,
        };
        let l = sort(vec![e(2, 100, 50, 0), e(1, 0, 90, 10), e(1, 0, 100, 0), e(4, 900, 1, 0)]);
        assert_eq!(l.iter().map(|e| e.from.month()).collect::<Vec<_>>(), [1, 2, 4]);
        assert_eq!(l[0].unexplained, 0);
        assert_eq!(gaps(&l), [(date(2027, 2, 28), date(2027, 4, 1))]);
    }

    #[test]
    fn recognizes_the_product_by_the_account_name() {
        assert_eq!(Product::by_name("Nu Tarjeta (física)"), Some(Product::NuCard));
        assert_eq!(Product::by_name("Nu Cuenta"), Some(Product::NuAccount));
        assert_eq!(Product::by_name("Nu CDT"), None);
        assert_eq!(Product::by_name("New account"), None);
    }

    #[test]
    fn ignores_other_documents() {
        assert_eq!(read(&["Payslip".into()]), None);
        assert_eq!(read(&["NEQUI sin periodo".into()]), None);
    }
}
