//! The translations, read the first time each language is used.

use super::Language;
use std::collections::HashMap;
use std::sync::LazyLock;

pub type Texts = HashMap<String, String>;
type Catalog = LazyLock<Texts>;

macro_rules! catalog {
    ($path:literal) => {{
        static TEXTS: Catalog = LazyLock::new(|| {
            serde_json::from_str(include_str!(concat!("../../../../languages/", $path)))
                .unwrap_or_default()
        });
        &TEXTS
    }};
}

/// Spanish is the text of the code itself.
pub fn server(language: Language) -> Option<&'static Texts> {
    Some(match language {
        Language::Es => return None,
        Language::En => catalog!("en/server.json"),
        Language::Fr => catalog!("fr/server.json"),
        Language::De => catalog!("de/server.json"),
        Language::Ru => catalog!("ru/server.json"),
    })
}

/// The names of the initial categories, by their identifier.
pub fn categories(language: Language) -> &'static Texts {
    match language {
        Language::Es => catalog!("es/categories.json"),
        Language::En => catalog!("en/categories.json"),
        Language::Fr => catalog!("fr/categories.json"),
        Language::De => catalog!("de/categories.json"),
        Language::Ru => catalog!("ru/categories.json"),
    }
}
