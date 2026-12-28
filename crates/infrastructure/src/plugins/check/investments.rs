use super::{adds_up, money};
use keel_domain::investments::statement::{CashKind, InvestmentStatement};
use std::fmt::{Result, Write};

pub fn describe(out: &mut String, s: &InvestmentStatement) -> Result {
    let known = |cents: Option<i64>| cents.map_or("not said".into(), money);
    writeln!(out, "Statement of `{}`, from {} to {}.", s.platform.code(), s.from, s.to)?;
    writeln!(out, "Opening cash: {}", known(s.opening_cash))?;
    for r in &s.cash {
        let kind = if r.kind == CashKind::Transfer { "transfer" } else { "other" };
        writeln!(out, "  {}  {:>18}  {kind}  {}", r.date, money(r.amount), r.description)?;
    }
    for o in &s.operations {
        let (kind, amount, fee) = (o.kind.code(), money(o.amount), money(o.fee));
        writeln!(out, "  {}  {amount:>18}  {kind} {} {}, fee {fee}", o.date, o.units, o.asset)?;
    }
    writeln!(out, "Final cash: {}", known(s.final_cash))?;
    for a in &s.assets {
        let units = a.units.map_or("units not said".into(), |u| format!("{u} units"));
        writeln!(out, "  {} ({}, {}): {units}", a.name, a.code, a.kind.code())?;
    }
    if s.opening_cash.is_none() || s.final_cash.is_none() {
        return writeln!(out, "Without both cash balances nobody can tell whether it adds up.");
    }
    adds_up(out, s.unexplained)
}
