use super::*;
use std::collections::BTreeSet;

fn keys(texts: &catalog::Texts) -> BTreeSet<&str> {
    texts.keys().map(String::as_str).collect()
}

#[test]
fn every_language_says_the_same_things() {
    let first = catalog::server(Language::En).unwrap();
    assert!(first.len() > 80);
    for l in Language::ALL.into_iter().filter(|l| *l != Language::Es) {
        let texts = catalog::server(l).unwrap();
        assert_eq!(keys(texts), keys(first), "{l:?}");
        for (text, said) in texts {
            assert!(!said.trim().is_empty(), "{l:?}: {text}");
            assert_eq!(text.matches("{}").count(), said.matches("{}").count(), "{l:?}: {text}");
        }
    }
}

#[test]
fn every_language_names_every_category() {
    let known = keys(catalog::categories(Language::Es));
    assert_eq!(known.len(), 30);
    for l in Language::ALL {
        assert_eq!(keys(catalog::categories(l)), known, "{l:?}");
    }
}

#[test]
fn says_what_it_knows_and_leaves_the_rest_in_spanish() {
    assert_eq!(Language::En.say("Gasto"), "Expense");
    assert_eq!(Language::Es.say("Gasto"), "Gasto");
    assert_eq!(Language::Ru.say("Nadie tradujo esto"), "Nadie tradujo esto");
    assert_eq!(Language::De.say_with("Préstamo: {}", "Auto {}"), "Darlehen: Auto {}");
}

#[test]
fn knows_the_language_of_a_device() {
    assert_eq!(Language::of_tag("fr-CA"), Some(Language::Fr));
    assert_eq!(Language::of_tag("EN_us"), Some(Language::En));
    assert_eq!(Language::of_tag("pt-BR"), None);
    assert_eq!(Language::of_tag(""), None);
}
