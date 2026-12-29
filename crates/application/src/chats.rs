//! Rules for the assistant when it talks through a chat of someone else, like Discord or Telegram.

use crate::region::NumberStyle;
use crate::{
    assistant::{
        settings::KeyState,
        tools::{Book, refit},
    },
    error::{AppError, AppResult, ErrorCode},
    input::check_id,
    transactions::TransactionInput,
};
use jiff::civil::Date;
use keel_domain::money::MAX_AMOUNT;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

pub const CODE_LASTS: i64 = 15 * 60;

/// After a while without talking, a new conversation starts: the old one would only cost more.
pub const SILENCE: i64 = 6 * 60 * 60;
/// Of a photo or a recording.
pub const MAX_FILE: u64 = 20 * 1024 * 1024;

#[derive(Deserialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct BotInput {
    pub token: String,
}

/// It travels in a header or in an address. `None` if it cannot be one.
pub fn check_token(value: &str) -> Option<String> {
    let token = value.trim();
    let clean = |b: u8| b.is_ascii_alphanumeric() || b"-_.:".contains(&b);
    (!token.is_empty() && token.len() <= 200 && token.bytes().all(clean)).then(|| token.to_owned())
}

/// What may be the code to link someone. Telegram puts a word before it when its link is opened.
pub fn code_in(content: &str) -> String {
    let content = content.trim();
    content.strip_prefix("/start").unwrap_or(content).trim().to_lowercase()
}

pub fn starts_conversation(content: &str) -> bool {
    let command = content.trim_start_matches('/').to_lowercase();
    [
        "nueva",
        "nuevo",
        "nueva conversación",
        "nueva conversacion", // Spanish
        "new",
        "new conversation",
        "nouvelle",
        "nouveau",
        "nouvelle conversation", // English and French
        "neu",
        "neues gespräch",
        "новый",
        "новая",
        "новый разговор", // German and Russian
    ]
    .contains(&command.as_str())
}

pub fn check_attachment(kind: &str, size: u64) -> AppResult<bool> {
    let sound = kind.starts_with("audio/");
    if (!sound && !kind.starts_with("image/")) || size > MAX_FILE {
        return Err(AppError::Invalid(ErrorCode::FileNotSupported));
    }
    Ok(sound)
}

#[derive(PartialEq, Eq)]
pub enum Action {
    Confirm,
    Cancel,
    Undo,
    Edit,
    Revise,
    Refresh,
}

pub fn proposal_action(value: &str) -> AppResult<(Action, String)> {
    let (action, id) = value.split_once(':').unwrap_or_default();
    let action = match action {
        "c" => Action::Confirm,
        "x" => Action::Cancel,
        "u" => Action::Undo,
        "e" => Action::Edit,
        "m" => Action::Revise,
        _ => Action::Refresh,
    };
    Ok((action, check_id(id)?))
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "banker/")]
pub struct BotStatus {
    /// Of the bot, which only the administrator can change.
    pub token: KeyState,
    pub connected: bool,
    /// The service did not accept the token: it has to be written again.
    pub rejected: bool,
    pub bot_name: Option<String>,
    /// Where the bot is found: to add it to a server, or to talk to it with the code already written.
    pub invite: Option<String>,
    /// Who it answers about the finances of this user.
    pub linked: Option<String>,
    /// What that person has to write to it, while it lasts.
    pub code: Option<String>,
}

/// From "25.000", "12,50" or "12.5" to cents. Where the point is for the decimals, the other way
/// around.
pub fn read_amount(text: &str, numbers: NumberStyle) -> Option<i64> {
    let turned = |c| match c {
        ',' if numbers == NumberStyle::Point => '.',
        '.' if numbers == NumberStyle::Point => ',',
        c => c,
    };
    let t: String = text.chars().filter(|c| !c.is_whitespace() && *c != '$').map(turned).collect();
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
pub fn read_date(text: &str) -> Option<Date> {
    let t = text.trim();
    t.parse().ok().or_else(|| {
        let mut parts = t.split('/');
        let (d, m, y) = (parts.next()?, parts.next()?, parts.next()?);
        Date::new(y.parse().ok()?, m.parse().ok()?, d.parse().ok()?).ok()
    })
}

/// What came back from the form, over what was proposed.
pub fn apply<'a>(
    book: &Book,
    d: &TransactionInput,
    fields: impl IntoIterator<Item = (&'a str, &'a str)>,
) -> AppResult<TransactionInput> {
    let invalid = AppError::Invalid;
    let mut d = d.clone();
    let (account, to) = (d.account_id.clone(), d.to_account_id.clone());
    for (field, value) in fields {
        match field {
            "amount" => {
                let n = read_amount(value, book.region.numbers)
                    .ok_or(invalid(ErrorCode::AmountNotPositive))?;
                d.amount = if d.amount < 0 { -n } else { n };
            }
            "description" => value.clone_into(&mut d.description),
            "date" => d.date = read_date(value).ok_or(invalid(ErrorCode::InvalidDate))?,
            "account" if !value.is_empty() => value.clone_into(&mut d.account_id),
            "to" if !value.is_empty() => d.to_account_id = Some(value.to_owned()),
            "category" => {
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
