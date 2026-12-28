//! `keel plugin check`: runs a plugin as Keel does and says what it read. For whoever makes one.

use super::{package, sandbox::Sandbox, statement};
use keel_domain::banks::Banks;
use keel_domain::statements::Statement;
use std::fmt::Write;
use std::path::Path;

/// Without an example, only whether it could be installed.
pub fn run(file: &Path, example: Option<&Path>) -> Result<String, String> {
    let bytes = std::fs::read(file).map_err(|e| format!("{}: {e}", file.display()))?;
    let package = package::open(&bytes).map_err(|e| e.to_string())?;
    let m = &package.manifest;
    let mut out = format!("{} {}, by {}. It can be installed.\n", m.name, m.version, m.author);
    let Some(example) = example else { return Ok(out) };
    let text =
        std::fs::read_to_string(example).map_err(|e| format!("{}: {e}", example.display()))?;
    let lines: Vec<String> = text.lines().map(str::to_owned).collect();
    let sandbox = Sandbox::open(&package.code)?;
    match statement(&sandbox, &Banks(m.products.clone()), &lines)? {
        Some(s) => describe(&mut out, &s).map_err(|e| e.to_string())?,
        None => out.push_str("It does not recognize that text as a statement.\n"),
    }
    Ok(out)
}

fn describe(out: &mut String, s: &Statement) -> std::fmt::Result {
    writeln!(out, "Statement of `{}`, from {} to {}.", s.product.code(), s.from, s.to)?;
    writeln!(out, "Opening balance: {}", money(s.opening_balance()))?;
    for r in &s.rows {
        writeln!(out, "  {}  {:>18}  {}", r.date, money(r.amount), r.description)?;
    }
    writeln!(out, "Final balance: {}", money(s.final_balance))?;
    if let Some(c) = &s.card {
        let old = c.lines.iter().filter(|l| !l.is_new).count();
        writeln!(
            out,
            "Due on {}, minimum {}, interest {}.",
            c.due,
            money(c.minimum),
            money(c.interest)
        )?;
        writeln!(out, "Purchases of earlier statements still being paid: {old}")?;
    }
    if s.unexplained == 0 {
        writeln!(out, "It adds up.")
    } else {
        writeln!(out, "It does NOT add up: the rows do not explain {}.", money(s.unexplained))
    }
}

fn money(cents: i64) -> String {
    let sign = if cents < 0 { "-" } else { "" };
    let cents = cents.unsigned_abs();
    format!("{sign}{}.{:02}", cents / 100, cents % 100)
}
