//! The language Keel speaks to each person. The texts are written in Spanish in the code, and that
//! text is what finds its translation: `languages/<code>/server.json`.
//!
//! To add a language: its folder in `languages`, and one line in each `match` of this file.

mod catalog;
mod categories;

pub use categories::name_categories;

use crate::categories::{CategoryReads, CategoryWrites};
use crate::error::AppResult;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "language/")]
pub enum Language {
    #[default]
    Es,
    En,
    Fr,
    De,
    Ru,
}

impl Language {
    pub const ALL: [Self; 5] = [Self::Es, Self::En, Self::Fr, Self::De, Self::Ru];

    pub fn code(self) -> &'static str {
        match self {
            Self::Es => "es",
            Self::En => "en",
            Self::Fr => "fr",
            Self::De => "de",
            Self::Ru => "ru",
        }
    }

    /// For the instructions of the model, which are in English.
    pub fn name(self) -> &'static str {
        match self {
            Self::Es => "Spanish",
            Self::En => "English",
            Self::Fr => "French",
            Self::De => "German",
            Self::Ru => "Russian",
        }
    }

    /// Of a tag such as `fr-CA`, if Keel speaks it.
    pub fn of_tag(tag: &str) -> Option<Self> {
        let spoken = tag.split(['-', '_']).next().unwrap_or_default().to_lowercase();
        Self::ALL.into_iter().find(|l| l.code() == spoken)
    }

    /// The translation of a text of the code. One that is missing stays in Spanish.
    pub fn say(self, text: &'static str) -> &'static str {
        catalog::server(self).and_then(|all| all.get(text)).map_or(text, |t| t.as_str())
    }

    /// The same, with a value in the place of `{}`.
    pub fn say_with(self, text: &'static str, value: &str) -> String {
        self.say(text).replacen("{}", value, 1)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "language/")]
pub struct LanguageChoice {
    /// Empty until the person says it: each device then uses its own.
    pub language: Option<Language>,
}

pub trait LanguageReads {
    fn chosen_language(&self) -> AppResult<Option<Language>>;

    fn language(&self) -> AppResult<Language> {
        Ok(self.chosen_language()?.unwrap_or_default())
    }
}

pub trait LanguageWrites {
    fn save_language(&self, language: Language) -> AppResult<()>;
}

pub fn show(s: &(impl LanguageReads + ?Sized)) -> AppResult<LanguageChoice> {
    Ok(LanguageChoice { language: s.chosen_language()? })
}

/// What the person wrote stays as it is. Only the categories that still have the name they came with
/// change it.
pub fn save(
    s: &(impl LanguageReads + LanguageWrites + CategoryReads + CategoryWrites + ?Sized),
    language: Language,
) -> AppResult<LanguageChoice> {
    s.save_language(language)?;
    name_categories(s, language)?;
    show(s)
}

#[cfg(test)]
mod tests;
