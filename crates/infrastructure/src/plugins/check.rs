//! `keel plugin check`: runs a plugin as Keel does and says what it read. For whoever makes one.
//! It asks nothing to any site.

mod companion;
mod investments;
mod prices;

use super::package::Broken;
use super::{investments as read_investments, needs, package, sandbox::Sandbox, statement};
use keel_application::plugins::Package;
use keel_domain::banks::Banks;
use keel_domain::investments::platforms::Platforms;
use keel_domain::statements::Statement;
use std::fmt::Write;
use std::path::Path;

/// Without an example, only whether it could be installed.
pub fn run(file: &Path, example: Option<&Path>) -> Result<String, String> {
    if let Some(said) = company(file)? {
        return Ok(said);
    }
    let (package, mut out) = open(file)?;
    let m = &package.manifest;
    let Some(example) = example else { return Ok(out) };
    let text = String::from_utf8_lossy(&read(example)?).into_owned();
    let lines: Vec<String> = text.lines().map(str::to_owned).collect();
    let sandbox = Sandbox::open(&package.code, &needs(m))?;
    let written = if m.platforms.is_empty() {
        let found = statement(&sandbox, &Banks(m.products.clone()), &lines)?;
        found.map(|s| describe(&mut out, &s))
    } else {
        let found = read_investments(&sandbox, &Platforms(m.platforms.clone()), &lines)?;
        found.map(|s| investments::describe(&mut out, &s))
    };
    match written {
        Some(written) => written.map_err(|e| e.to_string())?,
        None => out.push_str("It does not recognize that text as a statement.\n"),
    }
    Ok(out)
}

/// What address it asks for a code and, with what the site answered in a file, what it reads.
pub fn price(file: &Path, code: &str, answer: Option<&Path>) -> Result<String, String> {
    let (package, mut out) = open(file)?;
    let answer = answer.map(read).transpose()?;
    out.push_str(&prices::describe(&package, code, answer.as_deref())?);
    Ok(out)
}

/// Of one that has no code.
fn company(file: &Path) -> Result<Option<String>, String> {
    match super::companion::open(&read(file)?) {
        Ok(c) => Ok(Some(companion::describe(&c))),
        // It is another kind of plugin, or it cannot be opened at all.
        Err(Broken::NotACompanion) => Ok(None),
        Err(e) => Err(e.to_string()),
    }
}

fn open(file: &Path) -> Result<(Package, String), String> {
    let package = package::open(&read(file)?).map_err(|e| e.to_string())?;
    let m = &package.manifest;
    let mut out = format!("{} {}, by {}. It can be installed.\n", m.name, m.version, m.author);
    if !m.sites().is_empty() {
        let _ = writeln!(out, "It asks for prices to: {}", m.sites().join(", "));
    }
    Ok((package, out))
}

fn read(file: &Path) -> Result<Vec<u8>, String> {
    std::fs::read(file).map_err(|e| format!("{}: {e}", file.display()))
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
    adds_up(out, s.unexplained)
}

fn adds_up(out: &mut String, unexplained: i64) -> std::fmt::Result {
    if unexplained == 0 {
        writeln!(out, "It adds up.")
    } else {
        writeln!(out, "It does NOT add up: the rows do not explain {}.", money(unexplained))
    }
}

fn money(cents: i64) -> String {
    let sign = if cents < 0 { "-" } else { "" };
    let cents = cents.unsigned_abs();
    format!("{sign}{}.{:02}", cents / 100, cents % 100)
}
