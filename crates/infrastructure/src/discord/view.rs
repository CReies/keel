//! How a proposal looks in Discord, and the form to correct it.

use crate::assistant::{Book, ProposalStatus, ProposalView};
use crate::chats::{cards, talk};
use crate::error::ApiError;
use keel_application::categories::CategoryKind;
use keel_application::chats;
use keel_application::language::Language;
use keel_application::transactions::TransactionInput;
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

/// Text that is not read as mentions, nor turned into previews. A link shows where it goes.
pub fn text(content: &str) -> Value {
    let content = content.replace("](", "]\\(");
    json!({ "content": content, "flags": 4, "allowed_mentions": { "parse": [] } })
}

pub fn limit_reached(language: Language) -> Value {
    let mut v = text(language.say(talk::LIMIT));
    let go_on = button(PRIMARY, language.say(talk::LIMIT_BUTTON), talk::UNLOCK.into());
    v["components"] = json!([{ "type": 1, "components": [go_on] }]);
    v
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
    let card = cards::card(book, p);
    let mut lines: Vec<String> =
        card.lines.iter().map(|(name, value)| format!("**{name}:** {}", escape(value))).collect();
    if !card.similar.is_empty() {
        lines.push(format!(
            "\n**{}** {}",
            book.language.say(cards::REPEATED),
            book.language.say(cards::REPEATED_WHY)
        ));
        lines.extend(card.similar.iter().map(|s| escape(s)));
    }
    let description: String = lines.join("\n").chars().take(4000).collect();
    let is_open = p.status == ProposalStatus::Open;
    let buttons =
        card.buttons.into_iter().enumerate().map(|(i, b)| {
            button(if is_open && i == 0 { PRIMARY } else { NORMAL }, b.label, b.data)
        });
    let buttons: Vec<_> = buttons.collect();
    let rows =
        if buttons.is_empty() { json!([]) } else { json!([{ "type": 1, "components": buttons }]) };
    json!({
        "embeds": [{
            "title": card.title, "description": description, "color": card.color,
            "footer": { "text": card.status }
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
    options.push(option(book.language.say("Sin categoría"), "none", chosen.is_none()));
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
    let say = |text: &'static str| book.language.say(text);
    let field = |label: &'static str, component: Value| json!({ "type": 18, "label": say(label), "component": component });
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
        "title": say("Editar la propuesta"),
        "components": [
            field("Monto", input("amount", book.region.number(d.amount), true, 20)),
            field("Descripción", input("description", d.description.clone(), false, 200)),
            field("Fecha (año-mes-día)", input("date", d.date.to_string(), true, 10)),
            field(from, select("account", accounts(book, &d.account_id))),
            last
        ]
    }))
}

/// Read Discord components in their original order.
pub fn apply(
    book: &Book,
    d: &TransactionInput,
    form: &Value,
) -> Result<TransactionInput, ApiError> {
    let fields = form["components"].as_array().into_iter().flatten().filter_map(|part| {
        let k = &part["component"];
        let field = k["custom_id"].as_str()?;
        let value = k["value"].as_str().or(k["values"][0].as_str()).unwrap_or_default().trim();
        Some((field, value))
    });
    Ok(chats::apply(book, d, fields)?)
}

#[cfg(test)]
#[allow(clippy::inconsistent_digit_grouping)]
mod tests {
    use super::*;
    use keel_application::chats::{read_amount, read_date};
    use keel_application::region::{NumberStyle, Region};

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
            assert_eq!(read_amount(text, NumberStyle::Comma), Some(cents), "{text}");
        }
        for bad in ["", "0", "-5", "abc", "1,234", "5 mil", "."] {
            assert_eq!(read_amount(bad, NumberStyle::Comma), None, "{bad}");
        }
        assert_eq!(read_amount("1,250.05", NumberStyle::Point), Some(1_250_05));
        assert_eq!(read_amount("1.250", NumberStyle::Point), None);
        for numbers in [NumberStyle::Comma, NumberStyle::Point, NumberStyle::Space] {
            let region = Region { numbers, ..Region::default() };
            for cents in [5, 12_50, 25_000_00, 1_250_000_05] {
                assert_eq!(read_amount(&region.number(cents), numbers), Some(cents));
            }
        }
    }

    #[test]
    fn dates_and_text() {
        assert_eq!(text("[Bank](https://a.example)")["content"], "[Bank]\\(https://a.example)");
        let day = jiff::civil::date(2026, 12, 24);
        assert_eq!(read_date("2026-12-24"), Some(day));
        assert_eq!(read_date(" 24/12/2026 "), Some(day));
        assert_eq!(read_date("24/13/2026"), None);
        assert_eq!(escape("*a* [b](c) @x"), "\\*a\\* \\[b\\]\\(c\\) \\@x");
    }
}
