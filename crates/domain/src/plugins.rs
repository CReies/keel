//! The card of a plugin: what it is, what it brings and for which version of Keel it was made.

pub mod companion;
pub mod prices;
pub mod quotes;

use crate::banks::{BankProduct, NoticeRules, ProductKind};
use crate::investments::platforms::Platform;
use crate::statements::Product;
use companion::CompanionCard;
use prices::PriceSource;
use serde::{Deserialize, Deserializer, Serialize, Serializer, de::Error};
use std::collections::HashSet;
use std::fmt;
use std::str::FromStr;
use ts_rs::TS;

/// How Keel and a plugin talk to each other. It goes up when an older Keel would not understand it.
pub const FORMAT: u32 = 3;
/// The first one of each kind. Those of banks still work since the first.
const INVESTMENTS: u32 = 2;
const COMPANIONS: u32 = 3;

const MAX_NAME: usize = 40;
const MAX_LINE: usize = 200;
const MAX_LIST: usize = 30;

/// Three numbers. The largest one is the newest.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, TS)]
#[ts(export, export_to = "plugins/", type = "string")]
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
#[ts(export, export_to = "plugins/")]
pub enum PluginKind {
    /// Reads the statements of a bank.
    Bank,
    /// Reads the statements of a platform, says where prices are asked for, or both.
    Investment,
    /// Keeps the Banker company. It has a picture instead of code.
    Companion,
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
    /// Of investments.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub platforms: Vec<Platform>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub prices: Option<PriceSource>,
    /// Of a companion.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub companion: Option<CompanionCard>,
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
        match self.kind {
            PluginKind::Bank => self.bank(),
            PluginKind::Investment => self.investment(),
            PluginKind::Companion => self.company(),
        }
    }

    fn bank(&self) -> Result<(), String> {
        list("products", self.products.len())?;
        list("notices", self.notices.len())?;
        if self.products.is_empty() {
            return Err("a bank needs at least one product in `products`".into());
        }
        if !self.platforms.is_empty() || self.prices.is_some() {
            return Err("`platforms` and `prices` are only of a plugin of investments".into());
        }
        self.has_no_company()?;
        let mut codes = HashSet::new();
        for p in &self.products {
            if !codes.insert(&p.code) {
                return Err(format!("the product `{}` is twice", p.code.code()));
            }
            product(p)?;
        }
        self.notices.iter().try_for_each(notice)
    }

    fn investment(&self) -> Result<(), String> {
        if self.format < INVESTMENTS {
            return Err(format!("a plugin of investments has `format` {INVESTMENTS}"));
        }
        if !self.products.is_empty() || !self.notices.is_empty() {
            return Err("`products` and `notices` are only of a bank".into());
        }
        if self.platforms.is_empty() && self.prices.is_none() {
            return Err("a plugin of investments needs `platforms`, `prices` or both".into());
        }
        self.has_no_company()?;
        list("platforms", self.platforms.len())?;
        let mut codes = HashSet::new();
        for p in &self.platforms {
            line("platforms.name", &p.name, MAX_NAME)?;
            if !codes.insert(&p.code) {
                return Err(format!("the platform `{}` is twice", p.code.code()));
            }
        }
        self.prices.as_ref().map_or(Ok(()), PriceSource::check)
    }

    fn has_no_company(&self) -> Result<(), String> {
        let is_none = self.companion.is_none();
        is_none.then_some(()).ok_or_else(|| "`companion` is only of a companion".into())
    }

    fn company(&self) -> Result<(), String> {
        if self.format < COMPANIONS {
            return Err(format!("a companion has `format` {COMPANIONS}"));
        }
        if self.codes().next().is_some() || !self.notices.is_empty() || self.prices.is_some() {
            return Err("a companion only has `companion`: it reads nothing".into());
        }
        let card = self.companion.as_ref().ok_or("a companion needs `companion`")?;
        card.check(&self.id)
    }

    /// What it reads, of a bank or of a platform. None of them is of two plugins.
    pub fn codes(&self) -> impl Iterator<Item = &Product> {
        let platforms = self.platforms.iter().map(|p| &p.code);
        self.products.iter().map(|p| &p.code).chain(platforms)
    }

    /// The sites that Keel would ask for it.
    pub fn sites(&self) -> &[String] {
        self.prices.as_ref().map_or(&[], |p| &p.sites)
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
