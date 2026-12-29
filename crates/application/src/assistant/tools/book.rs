use super::Told;
use crate::accounts::{self, Account, AccountKind};
use crate::categories::{Category, CategoryKind};
use crate::error::AppResult;
use crate::language::Language;
use crate::region::Region;
use jiff::civil::Date;
use keel_domain::text::normalize;

/// What this person has, to understand what they say. It is read once per turn.
pub struct Book {
    pub today: Date,
    pub accounts: Vec<Account>,
    pub categories: Vec<Category>,
    pub region: Region,
    pub language: Language,
}

fn one_line(name: &str) -> String {
    name.split(char::is_whitespace).filter(|w| !w.is_empty()).collect::<Vec<_>>().join(" ")
}

impl Book {
    pub fn read(c: &dyn crate::Reading, today: Date) -> AppResult<Self> {
        let mut accounts = accounts::all(c, today)?;
        accounts.retain(|a| !a.archived);
        let mut categories = c.categories()?;
        categories.retain(|k| !k.archived);
        // They go in the instructions of the model, one in each line.
        accounts.iter_mut().for_each(|a| a.name = one_line(&a.name));
        categories.iter_mut().for_each(|k| k.name = one_line(&k.name));
        Ok(Self { today, accounts, categories, region: c.region()?, language: c.language()? })
    }

    /// Those one pays with. Investments and loans have their own screens.
    pub fn payable(&self) -> impl Iterator<Item = &Account> {
        self.accounts
            .iter()
            .filter(|a| !matches!(a.kind, AccountKind::Investment | AccountKind::Loan))
    }

    pub fn account_list(&self) -> String {
        self.payable()
            .map(|a| {
                let kind = match a.kind {
                    AccountKind::Card => "credit card",
                    AccountKind::Cash => "cash",
                    AccountKind::Wallet => "wallet",
                    _ => "bank",
                };
                format!("- {} ({kind}, {})\n", a.name, a.currency.code())
            })
            .collect()
    }

    pub fn category_list(&self, kind: CategoryKind) -> String {
        self.categories
            .iter()
            .filter(|k| k.kind == kind && !k.system)
            .map(|k| format!("- {}\n", self.path(k)))
            .collect()
    }

    pub fn path(&self, k: &Category) -> String {
        match k.parent_id.as_ref().and_then(|id| self.categories.iter().find(|p| p.id == *id)) {
            Some(parent) => format!("{} > {}", parent.name, k.name),
            None => k.name.clone(),
        }
    }

    pub fn category_path(&self, id: Option<&str>) -> String {
        let found = id.and_then(|id| self.categories.iter().find(|k| k.id == id));
        found.map_or_else(|| self.language.say("Sin categoría").into(), |k| self.path(k))
    }

    pub fn account_name(&self, id: &str) -> &str {
        self.accounts.iter().find(|a| a.id == id).map_or("?", |a| &a.name)
    }

    pub(super) fn account(&self, name: &str) -> Told<&Account> {
        let wanted = normalize(name.trim());
        self.payable().find(|a| normalize(&a.name) == wanted).ok_or_else(|| {
            let names: Vec<_> = self.payable().map(|a| a.name.as_str()).collect();
            format!(
                "There is no account named that. Accounts: {}. If unsure, ask the user.",
                names.join("; ")
            )
        })
    }

    pub(super) fn category(&self, name: &str, kind: CategoryKind) -> Told<&Category> {
        let wanted = normalize(name.trim());
        let of_kind = || self.categories.iter().filter(|k| k.kind == kind && !k.system);
        if let Some(exact) = of_kind().find(|k| normalize(&self.path(k)) == wanted) {
            return Ok(exact);
        }
        let mut same = of_kind().filter(|k| normalize(&k.name) == wanted);
        match (same.next(), same.next()) {
            (Some(one), None) => Ok(one),
            _ => Err(
                "That category is not in the list. Use one exactly as written, or leave it out."
                    .into(),
            ),
        }
    }
}
