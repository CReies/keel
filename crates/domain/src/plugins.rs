//! The card of a plugin: what it is, what it brings and for which version of Keel it was made.

use crate::banks::{BankProduct, NoticeRules, ProductKind};
use serde::{Deserialize, Deserializer, Serialize, Serializer, de::Error};
use std::collections::HashSet;
use std::fmt;
use std::str::FromStr;
use ts_rs::TS;

/// How Keel and a plugin talk to each other. It goes up when an older Keel would not understand it.
pub const FORMAT: u32 = 1;

const MAX_NAME: usize = 40;
const MAX_LINE: usize = 200;
const MAX_LIST: usize = 30;

/// Three numbers. The largest one is the newest.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, TS)]
#[ts(export, type = "string")]
pub struct Version(u32, u32, u32);

impl FromStr for Version {
    type Err = &'static str;

    fn from_str(text: &str) -> Result<Self, Self::Err> {
        let number = |t: &str| {
            let digits = (1..=6).contains(&t.len()) && t.bytes().all(|b| b.is_ascii_digit());
            digits.then(|| t.parse().ok()).flatten()
        };
        let parts: Option<Vec<u32>> = text.split('.').map(number).collect();
        match parts.as_deref() {
            Some(&[major, minor, patch]) => Ok(Self(major, minor, patch)),
            _ => Err("a version has three numbers, such as 1.0.0"),
        }
    }
}

impl fmt::Display for Version {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{}.{}.{}", self.0, self.1, self.2)
    }
}

impl Serialize for Version {
    fn serialize<S: Serializer>(&self, s: S) -> Result<S::Ok, S::Error> {
        s.collect_str(self)
    }
}

impl<'de> Deserialize<'de> for Version {
    fn deserialize<D: Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        String::deserialize(d)?.parse().map_err(D::Error::custom)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export)]
pub enum PluginKind {
    /// Reads the statements of a bank.
    Bank,
}

/// `plugin.json`
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Manifest {
    pub format: u32,
    pub id: String,
    pub kind: PluginKind,
    pub name: String,
    pub version: Version,
    pub author: String,
    #[serde(default)]
    pub description: String,
    /// Of a bank.
    #[serde(default)]
    pub products: Vec<BankProduct>,
    #[serde(default)]
    pub notices: Vec<NoticeRules>,
}

/// Letters, numbers and hyphens: it is also part of an address and of the name of a file.
pub fn is_id(id: &str) -> bool {
    let known = |b: u8| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-';
    (1..=MAX_NAME).contains(&id.len()) && id.bytes().all(known) && !id.starts_with('-')
}

impl Manifest {
    /// What is wrong with it, if anything. Whoever makes the plugin sees it.
    pub fn check(&self) -> Result<(), String> {
        if !is_id(&self.id) {
            return Err("`id` only has lowercase letters, numbers and hyphens, 40 at most".into());
        }
        line("name", &self.name, MAX_NAME)?;
        line("author", &self.author, MAX_NAME)?;
        if !self.description.is_empty() {
            line("description", &self.description, MAX_LINE)?;
        }
        list("products", self.products.len())?;
        list("notices", self.notices.len())?;
        if self.products.is_empty() {
            return Err("a bank needs at least one product in `products`".into());
        }
        let mut codes = HashSet::new();
        for p in &self.products {
            if !codes.insert(&p.code) {
                return Err(format!("the product `{}` is twice", p.code.code()));
            }
            product(p)?;
        }
        self.notices.iter().try_for_each(notice)
    }
}

fn product(p: &BankProduct) -> Result<(), String> {
    line("products.name", &p.name, MAX_NAME)?;
    lines("products.known_as", &p.known_as)?;
    if p.kind == ProductKind::Card && !p.card.terms(1, 1).is_valid() {
        return Err(format!("`card` of the product `{}` is not valid", p.code.code()));
    }
    Ok(())
}

fn notice(n: &NoticeRules) -> Result<(), String> {
    line("notices.app", &n.app, MAX_LINE)?;
    line("notices.label", &n.label, MAX_NAME)?;
    list("notices.rules", n.rules.len())?;
    for r in &n.rules {
        line("notices.rules.source", &r.source, MAX_NAME)?;
        lines("notices.rules.says", &r.says)?;
    }
    Ok(())
}

fn list(field: &str, count: usize) -> Result<(), String> {
    if count > MAX_LIST { Err(format!("`{field}` has more than {MAX_LIST}")) } else { Ok(()) }
}

fn lines(field: &str, texts: &[String]) -> Result<(), String> {
    list(field, texts.len())?;
    texts.iter().try_for_each(|t| line(field, t, MAX_NAME))
}

/// It is shown before installing: nothing that hides or moves the rest of the text.
fn line(field: &str, text: &str, max: usize) -> Result<(), String> {
    let hidden = |c: char| {
        c.is_control()
            || matches!(c, '\u{200b}'..='\u{200f}' | '\u{2028}'..='\u{202e}' | '\u{2060}'..='\u{206f}' | '\u{feff}')
    };
    if text.trim().is_empty() || text.trim() != text || text.contains(hidden) {
        return Err(format!("`{field}` is empty or has characters that are not seen"));
    }
    if text.chars().count() > max {
        return Err(format!("`{field}` has more than {max} characters"));
    }
    Ok(())
}

#[cfg(test)]
mod tests;
