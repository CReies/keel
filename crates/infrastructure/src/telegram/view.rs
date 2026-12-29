//! How things look in Telegram. Without its formats: what comes from outside is shown as it is.

use crate::assistant::{Book, ProposalStatus, ProposalView};
use crate::chats::{cards, talk};
use keel_application::language::Language;
use serde_json::{Value, json};

/// Telegram accepts up to 4096 characters per message.
pub const SIZE: usize = 3500;

/// Without previews of the links: opening one would tell that it was read.
pub fn text(content: &str) -> Value {
    // The model may write as if for a page.
    let content = content.replace("**", "");
    json!({ "text": content, "link_preview_options": { "is_disabled": true } })
}

fn keyboard(buttons: &[(&str, &str)]) -> Value {
    let row: Vec<_> = buttons
        .iter()
        .map(|(label, data)| json!({ "text": label, "callback_data": data }))
        .collect();
    if row.is_empty() {
        json!({ "inline_keyboard": [] })
    } else {
        json!({ "inline_keyboard": [row] })
    }
}

pub fn limit_reached(language: Language) -> Value {
    let mut v = text(language.say(talk::LIMIT));
    v["reply_markup"] = keyboard(&[(language.say(talk::LIMIT_BUTTON), talk::UNLOCK)]);
    v
}

pub fn card(book: &Book, p: &ProposalView) -> Value {
    let card = cards::card(book, p);
    let mut lines = vec![card.title, String::new()];
    lines.extend(card.lines.iter().map(|(name, value)| format!("{name}: {value}")));
    if !card.similar.is_empty() {
        lines.push(format!(
            "\n{} {}",
            book.language.say(cards::REPEATED),
            book.language.say(cards::REPEATED_WHY)
        ));
        lines.extend(card.similar);
    }
    lines.push(format!("\n{}.", card.status));
    if p.status == ProposalStatus::Open {
        lines.push(book.language.say("Para corregirlo, escríbeme qué cambia.").into());
    }
    // There are no forms here: it is corrected by writing.
    let buttons = card.buttons.iter().filter(|b| !b.data.starts_with("e:"));
    let buttons: Vec<_> = buttons.map(|b| (b.label, b.data.as_str())).collect();
    let content: String = lines.join("\n").chars().take(SIZE).collect();
    json!({ "text": content, "link_preview_options": { "is_disabled": true },
        "reply_markup": keyboard(&buttons) })
}
