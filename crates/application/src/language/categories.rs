//! The initial categories, named in the language of the person.

use super::{Language, catalog};
use crate::categories::{CategoryReads, CategoryWrites};
use crate::error::AppResult;

/// Those the person renamed stay as they are, and so does one whose new name is already taken.
pub fn name_categories(
    s: &(impl CategoryReads + CategoryWrites + ?Sized),
    language: Language,
) -> AppResult<()> {
    let names = catalog::categories(language);
    let all = s.categories()?;
    for c in &all {
        let Some(name) = names.get(&c.id).filter(|n| **n != c.name) else { continue };
        let initial = Language::ALL
            .into_iter()
            .any(|l| catalog::categories(l).get(&c.id).is_some_and(|n| *n == c.name));
        let taken = all
            .iter()
            .any(|o| o.id != c.id && o.kind == c.kind && o.name.eq_ignore_ascii_case(name));
        if initial && !taken {
            s.edit_category(&c.id, name, c.archived)?;
        }
    }
    Ok(())
}
