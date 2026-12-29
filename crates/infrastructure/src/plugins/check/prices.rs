use crate::clock::Clock;
use crate::plugins::prices::{address, prices};
use crate::plugins::{needs, sandbox::Sandbox};
use jiff::ToSpan;
use keel_application::plugins::Package;
use keel_domain::plugins::{prices::is_code, quotes::Question};
use std::fmt::Write;

pub fn describe(package: &Package, code: &str, answer: Option<&[u8]>) -> Result<String, String> {
    let source = package.manifest.prices.as_ref().ok_or("it does not bring `prices`")?;
    if !is_code(code) {
        return Err(format!("`{code}` is not a code"));
    }
    let to = Clock::system().map_err(|e| e.to_string())?.today();
    // With an answer that was saved some day, whatever dates it has.
    let from = if answer.is_some() { jiff::civil::date(2000, 1, 1) } else { to - 40.days() };
    let q = Question { code: code.into(), from, to };
    let sandbox = Sandbox::open(&package.code, &needs(&package.manifest))?;
    let Some(url) = address(&sandbox, source, &q).map_err(|e| e.to_string())? else {
        return Ok("It does not understand that code.\n".into());
    };
    let mut out = format!("For `{code}` it asks: {url}\n");
    if let Some(key) = &source.key {
        let _ = writeln!(out, "Keel adds the key in `{}`.", key.name);
    }
    let Some(answer) = answer else { return Ok(out) };
    match prices(&sandbox, &q, answer, None).map_err(|e| e.to_string())? {
        None => out.push_str("It finds no price in that answer.\n"),
        Some(found) => {
            for (date, price) in &found {
                let _ = writeln!(out, "  {date}  {price}");
            }
            let _ = writeln!(out, "Prices: {}", found.len());
        }
    }
    Ok(out)
}
