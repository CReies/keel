//! How a proposal looks in Discord, and the form to correct it.

use crate::assistant::{Book, ProposalStatus, ProposalView, refit};
use crate::error::{ApiError, ErrorCode};
use jiff::civil::Date;
use keel_application::categories::CategoryKind;
use keel_application::transactions::TransactionInput;
use keel_domain::cards::CardNature;
use keel_domain::money::{Currency, MAX_AMOUNT};
use keel_domain::transactions::TransactionKind;
use rusqlite::Connection;
use serde_json::{Value, json};

/// Those that fit in a list of Discord.
const OPTIONS: usize = 25;

/// Styles of a button.
const PRIMARY: u8 = 1;
const NORMAL: u8 = 2;

fn button(style: u8, label: &str, id: String) -> Value {
    json!({ "type": 2, "style": style, "label": label, "custom_id": id })
}

/// Text that is not read as mentions, nor turned into previews.
pub fn text(content: &str) -> Value {
    json!({ "content": content, "flags": 4, "allowed_mentions": { "parse": [] } })
}

pub fn limit_reached() -> Value {
    let mut v = text(
        "Llegaste al tope del mes que pusiste en Keel. Si quieres, sigue y vuelve a enviarme el mensaje.",
    );
    let go_on = button(PRIMARY, "Seguir usándolo este mes", "unlock".into());
    v["components"] = json!([{ "type": 1, "components": [go_on] }]);
    v
}

/// `$ 25.000`, with cents only if there are any.
fn amount(cents: i64, currency: Currency) -> String {
    let symbol = match currency {
        Currency::Cop => "$",
        Currency::Usd => "US$",
        Currency::Eur => "€",
    };
    format!("{symbol} {}", plain_amount(cents))
}

fn plain_amount(cents: i64) -> String {
    let n = cents.unsigned_abs();
    let digits = (n / 100).to_string();
    let mut whole = String::new();
    for (i, d) in digits.chars().enumerate() {
        if i > 0 && (digits.len() - i).is_multiple_of(3) {
            whole.push('.');
        }
        whole.push(d);
    }
    if n.is_multiple_of(100) { whole } else { format!("{whole},{:02}", n % 100) }
}

/// From "25.000", "12,50" or "12.5" to cents.
fn read_amount(text: &str) -> Option<i64> {
    let t: String = text.chars().filter(|c| !c.is_whitespace() && *c != '$').collect();
    let (whole, fraction) = match (t.split_once(','), t.rsplit_once('.')) {
        (Some((w, f)), _) => (w.replace('.', ""), f.to_owned()),
        // One or two digits after a point are cents; three are thousands.
        (None, Some((w, f))) if f.len() < 3 => (w.replace('.', ""), f.to_owned()),
        _ => (t.replace('.', ""), String::new()),
    };
    let digits = |t: &str| t.bytes().all(|b| b.is_ascii_digit());
    let fits = !whole.is_empty() && whole.len() <= 14 && fraction.len() <= 2;
    if !fits || !digits(&whole) || !digits(&fraction) {
        return None;
    }
    format!("{whole}{fraction:0<2}").parse().ok().filter(|n| (1..=MAX_AMOUNT).contains(n))
}

/// `2026-12-24` or `24/12/2026`.
fn read_date(text: &str) -> Option<Date> {
    let t = text.trim();
    t.parse().ok().or_else(|| {
        let mut parts = t.split('/');
        let (d, m, y) = (parts.next()?, parts.next()?, parts.next()?);
        Date::new(y.parse().ok()?, m.parse().ok()?, d.parse().ok()?).ok()
    })
}

/// Discord reads some signs as format: what comes from outside is shown as it is.
fn escape(t: &str) -> String {
    let mut out = String::new();
    for c in t.chars() {
        if "\\*_~`|>#[]()<:@-".contains(c) {
            out.push('\\');
        }
        out.push(c);
    }
    out
}

pub fn card(book: &Book, p: &ProposalView) -> Value {
    let d = &p.data;
    let currency =
        |id: &str| book.accounts.iter().find(|a| a.id == id).map_or(Currency::Cop, |a| a.currency);
    let nature = d.card.as_ref().map(|k| k.nature);
    let kind = match (d.kind, nature) {
        (TransactionKind::Transfer, Some(CardNature::Payment)) => "Pago de tarjeta",
        (TransactionKind::Transfer, _) => "Transferencia",
        _ if d.amount < 0 => "Devolución",
        (TransactionKind::Income, _) => "Ingreso",
        _ => "Gasto",
    };
    let mut lines = vec![];
    let mut line = |name: &str, value: &str| lines.push(format!("**{name}:** {}", escape(value)));
    if !d.description.is_empty() {
        line("Descripción", &d.description);
    }
    let account = book.account_name(&d.account_id);
    if let Some(to) = &d.to_account_id {
        line("Desde", account);
        let arrives = d.to_amount.map(|a| format!(", llegan {}", amount(a, currency(to))));
        line("Hacia", &format!("{}{}", book.account_name(to), arrives.unwrap_or_default()));
    } else {
        line("Cuenta", account);
        line("Categoría", &book.category_path(d.category_id.as_deref()));
    }
    let today = if d.date == book.today { " (hoy)" } else { "" };
    line("Fecha", &format!("{}{today}", d.date.strftime("%d/%m/%Y")));
    if let Some(k) = &d.card
        && matches!(k.nature, CardNature::Purchase | CardNature::Advance)
    {
        let interest = match (k.installments, k.with_interest) {
            (1, _) => "",
            (_, true) => ", con interés",
            _ => ", sin interés",
        };
        line("Cuotas", &format!("{}{interest}", k.installments));
    }
    if d.charges_gmf {
        line("4x1000", "se suma");
    }
    if !d.note.is_empty() {
        line("Nota", &d.note);
    }
    match p.files.len() {
        0 => {}
        1 => line("Adjuntos", "1 foto"),
        n => line("Adjuntos", &format!("{n} fotos")),
    }
    if !p.similar.is_empty() {
        lines.push("\n**Puede estar repetido.** Mismo monto y misma cuenta:".into());
        for s in &p.similar {
            let name = if s.description.is_empty() { "Sin descripción" } else { &s.description };
            let waiting = if s.waiting { " (propuesto antes, sin confirmar)" } else { "" };
            lines.push(format!("{}, {}{waiting}", escape(name), escape(&s.date)));
        }
    }
    let id = |action: &str| format!("{action}:{}", p.id);
    let (status, color, buttons) = match p.status {
        ProposalStatus::Open => (
            if p.changes_saved {
                "Al confirmar, cambia el que ya guardaste"
            } else {
                "Nada se guarda hasta que lo confirmes"
            },
            0x003A_3CA6,
            vec![
                button(PRIMARY, "Confirmar", id("c")),
                button(NORMAL, "Editar", id("e")),
                button(NORMAL, "Cancelar", id("x")),
            ],
        ),
        ProposalStatus::Confirmed => {
            let undo = if p.changes_saved { "Dejarlo como estaba" } else { "Deshacer" };
            ("Guardado", 0x001C_7A52, vec![button(NORMAL, undo, id("u"))])
        }
        ProposalStatus::Cancelled => ("Cancelado", 0x0074_877C, vec![]),
        ProposalStatus::Replaced => ("Corregido más abajo", 0x0074_877C, vec![]),
        ProposalStatus::Expired => ("Venció sin confirmar", 0x0074_877C, vec![]),
        ProposalStatus::Undone => ("Eliminado", 0x0074_877C, vec![]),
    };
    let description: String = lines.join("\n").chars().take(4000).collect();
    let rows =
        if buttons.is_empty() { json!([]) } else { json!([{ "type": 1, "components": buttons }]) };
    json!({
        "embeds": [{
            "title": format!("{kind}: {}", amount(d.amount, currency(&d.account_id))),
            "description": description, "color": color, "footer": { "text": status }
        }],
        "components": rows,
        "allowed_mentions": { "parse": [] }
    })
}

fn option(label: &str, value: &str, chosen: bool) -> Value {
    let label: String = label.chars().take(100).collect();
    json!({ "label": label, "value": value, "default": chosen })
}

/// The chosen category and those used the most.
fn categories(c: &Connection, book: &Book, d: &TransactionInput) -> rusqlite::Result<Vec<Value>> {
    let kind = if d.kind == TransactionKind::Income {
        CategoryKind::Income
    } else {
        CategoryKind::Expense
    };
    let used: Vec<String> = c
        .prepare_cached(
            "SELECT p.category_id FROM entries p JOIN transactions m ON m.id = p.transaction_id
             WHERE m.deleted_at IS NULL AND p.role = 'main' AND p.category_id IS NOT NULL
             GROUP BY 1 ORDER BY count(*) DESC, 1",
        )?
        .query_map([], |f| f.get(0))?
        .collect::<Result<_, _>>()?;
    let rank = |id: &str| used.iter().position(|u| u == id).unwrap_or(usize::MAX);
    let mut all: Vec<_> = book.categories.iter().filter(|k| k.kind == kind && !k.system).collect();
    let chosen = d.category_id.as_deref();
    all.sort_by_key(|k| (Some(k.id.as_str()) != chosen, rank(&k.id)));
    let mut options: Vec<_> = all
        .into_iter()
        .take(OPTIONS - 1)
        .map(|k| option(&book.path(k), &k.id, Some(k.id.as_str()) == chosen))
        .collect();
    options.push(option("Sin categoría", "none", chosen.is_none()));
    Ok(options)
}

fn accounts(book: &Book, chosen: &str) -> Vec<Value> {
    let mut all: Vec<_> = book.payable().collect();
    all.sort_by_key(|a| a.id != chosen);
    all.into_iter().take(OPTIONS).map(|a| option(&a.name, &a.id, a.id == chosen)).collect()
}

/// Five fields at most: the rest is corrected by writing, or in Keel.
pub fn form(c: &Connection, book: &Book, p: &ProposalView) -> rusqlite::Result<Value> {
    let d = &p.data;
    let field = |label: &str, component: Value| json!({ "type": 18, "label": label, "component": component });
    let input = |id: &str, value: String, required: bool, max: u32| {
        json!({ "type": 4, "custom_id": id, "style": 1, "value": value, "required": required,
            "max_length": max })
    };
    let select =
        |id: &str, options: Vec<Value>| json!({ "type": 3, "custom_id": id, "options": options });
    let (from, last) = match &d.to_account_id {
        Some(to) => ("Desde", field("Hacia", select("to", accounts(book, to)))),
        None => ("Cuenta", field("Categoría", select("category", categories(c, book, d)?))),
    };
    Ok(json!({
        "custom_id": format!("m:{}", p.id),
        "title": "Editar la propuesta",
        "components": [
            field("Monto", input("amount", plain_amount(d.amount), true, 20)),
            field("Descripción", input("description", d.description.clone(), false, 200)),
            field("Fecha (año-mes-día)", input("date", d.date.to_string(), true, 10)),
            field(from, select("account", accounts(book, &d.account_id))),
            last
        ]
    }))
}

/// What came back from the form, over what was proposed.
pub fn apply(
    book: &Book,
    d: &TransactionInput,
    form: &Value,
) -> Result<TransactionInput, ApiError> {
    let invalid = ApiError::Invalid;
    let mut d = d.clone();
    let (account, to) = (d.account_id.clone(), d.to_account_id.clone());
    for part in form["components"].as_array().into_iter().flatten() {
        let k = &part["component"];
        let value = k["value"].as_str().or(k["values"][0].as_str()).unwrap_or_default().trim();
        match k["custom_id"].as_str() {
            Some("amount") => {
                let n = read_amount(value).ok_or(invalid(ErrorCode::AmountNotPositive))?;
                d.amount = if d.amount < 0 { -n } else { n };
            }
            Some("description") => value.clone_into(&mut d.description),
            Some("date") => d.date = read_date(value).ok_or(invalid(ErrorCode::InvalidDate))?,
            Some("account") if !value.is_empty() => value.clone_into(&mut d.account_id),
            Some("to") if !value.is_empty() => d.to_account_id = Some(value.to_owned()),
            Some("category") => {
                d.category_id =
                    Some(value).filter(|v| !v.is_empty() && *v != "none").map(str::to_owned);
            }
            _ => {}
        }
    }
    if d.date > book.today {
        return Err(invalid(ErrorCode::FutureDate));
    }
    if (&d.account_id, &d.to_account_id) != (&account, &to) {
        refit(book, &mut d);
        let currency = |id: &str| book.accounts.iter().find(|a| a.id == id).map(|a| a.currency);
        let target = d.to_account_id.as_deref().map(currency);
        if target == Some(currency(&d.account_id)) {
            d.to_amount = None;
        }
    }
    Ok(d)
}

#[cfg(test)]
#[allow(clippy::inconsistent_digit_grouping)]
mod tests {
    use super::*;

    #[test]
    fn amounts_are_read_as_they_are_written_here() {
        for (text, cents) in [
            ("25.000", 25_000_00),
            ("25000", 25_000_00),
            ("$ 1.250.000", 1_250_000_00),
            ("12,5", 12_50),
            ("12.50", 12_50),
            ("1.250,05", 1_250_05),
        ] {
            assert_eq!(read_amount(text), Some(cents), "{text}");
            assert_eq!(read_amount(&plain_amount(cents)), Some(cents));
        }
        for bad in ["", "0", "-5", "abc", "1,234", "5 mil", "."] {
            assert_eq!(read_amount(bad), None, "{bad}");
        }
        assert_eq!(amount(-1_250_05, Currency::Usd), "US$ 1.250,05");
    }

    #[test]
    fn dates_and_text() {
        let day = jiff::civil::date(2026, 12, 24);
        assert_eq!(read_date("2026-12-24"), Some(day));
        assert_eq!(read_date(" 24/12/2026 "), Some(day));
        assert_eq!(read_date("24/13/2026"), None);
        assert_eq!(escape("*a* [b](c) @x"), "\\*a\\* \\[b\\]\\(c\\) \\@x");
    }
}
