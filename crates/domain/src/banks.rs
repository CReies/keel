//! What a plugin says about a bank: its products, how it calculates and how its app notifies.

use crate::cards::{CardTerms, ExcessPolicy, InterestMethod, PaymentRule};
use crate::money::Currency;
use crate::statements::Product;
use crate::text::normalize;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

/// The kind of account it is kept in.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "plugins/")]
pub enum ProductKind {
    Bank,
    Wallet,
    Card,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct BankProduct {
    pub code: Product,
    /// The one of the account that is created for it.
    pub name: String,
    pub kind: ProductKind,
    pub currency: Currency,
    /// Names of account it is recognized by: having every word of any of them, in any order.
    #[serde(default)]
    pub known_as: Vec<String>,
    /// How the bank calculates, if it is a card.
    #[serde(default)]
    pub card: CardStyle,
}

/// How a card calculates. What is left out is what most banks do.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct CardStyle {
    /// If not, the statement is dated the day after the period ends.
    pub includes_cutoff_day: bool,
    pub interest_method: InterestMethod,
    /// The interest of the first period is charged in the second cutoff.
    pub defers_first_interest: bool,
    pub charges_payment_day: bool,
    pub excess: ExcessPolicy,
    pub truncates_installments: bool,
    /// Percentage of the minimum that avoids late interest.
    pub alternative_percent: Option<u8>,
}

impl Default for CardStyle {
    fn default() -> Self {
        Self {
            includes_cutoff_day: true,
            interest_method: InterestMethod::Daily,
            defers_first_interest: false,
            charges_payment_day: false,
            excess: ExcessPolicy::LastInstallments,
            truncates_installments: false,
            alternative_percent: None,
        }
    }
}

impl CardStyle {
    /// `last_day` is the last one that the statements include.
    pub fn terms(&self, last_day: i8, due_day: i8) -> CardTerms {
        let cutoff_day = if self.includes_cutoff_day { last_day } else { last_day % 31 + 1 };
        CardTerms {
            includes_cutoff_day: self.includes_cutoff_day,
            interest_method: self.interest_method,
            defers_first_interest: self.defers_first_interest,
            charges_payment_day: self.charges_payment_day,
            excess: self.excess,
            truncates_installments: self.truncates_installments,
            alternative_percent: self.alternative_percent,
            ..CardTerms::new(cutoff_day, PaymentRule::DayOfMonth(due_day))
        }
    }
}

/// How to tell apart the notifications that the app of a bank shows in the phone.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct NoticeRules {
    /// Of its Android package.
    pub app: String,
    pub label: String,
    /// The first one that fits wins.
    pub rules: Vec<NoticeRule>,
    /// What fits in no rule does not matter.
    #[serde(default)]
    pub ignores_rest: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "plugins/")]
pub struct NoticeRule {
    /// Any of them is enough, also as the beginning of a word.
    pub says: Vec<String>,
    /// The name its account is remembered by.
    pub source: String,
}

/// Every product that the installed plugins know.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Banks(pub Vec<BankProduct>);

impl Banks {
    pub fn get(&self, product: &Product) -> Option<&BankProduct> {
        self.0.iter().find(|p| p.code == *product)
    }

    /// The usual one, if nobody knows the product.
    pub fn style(&self, product: &Product) -> CardStyle {
        self.get(product).map(|p| p.card.clone()).unwrap_or_default()
    }

    /// The product an account name seems to refer to: the one that says the most words of it.
    pub fn by_name(&self, name: &str) -> Option<&BankProduct> {
        let name = normalize(name);
        let words: Vec<&str> = words(&name).collect();
        // A CDT is of a bank, but it is not one of its accounts.
        if words.contains(&"cdt") {
            return None;
        }
        let fits = |known: &str| {
            let known = normalize(known);
            let count = self::words(&known).count();
            (count > 0 && self::words(&known).all(|w| words.contains(&w))).then_some(count)
        };
        let best = |p: &BankProduct| p.known_as.iter().filter_map(|n| fits(n)).max();
        // The first one of the best ones.
        let found = self.0.iter().rev().filter_map(|p| Some((best(p)?, p)));
        found.max_by_key(|(count, _)| *count).map(|(_, p)| p)
    }
}

fn words(text: &str) -> impl Iterator<Item = &str> {
    text.split(|c: char| !c.is_alphanumeric()).filter(|w| !w.is_empty())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn banks() -> Banks {
        let of = |code: &str, known_as: &[&str]| BankProduct {
            code: Product::parse(code).unwrap(),
            name: code.into(),
            kind: ProductKind::Bank,
            currency: Currency::Cop,
            known_as: known_as.iter().map(|n| (*n).to_owned()).collect(),
            card: CardStyle::default(),
        };
        Banks(vec![
            of("nu_account", &["nu cuenta", "nu ahorros"]),
            of("nu_card", &["nu tarjeta", "nu crédito"]),
            of("wallet", &["nequi"]),
        ])
    }

    #[test]
    fn recognizes_the_product_by_the_account_name() {
        let banks = banks();
        let code = |name: &str| banks.by_name(name).map(|p| p.code.code().to_owned());
        assert_eq!(code("Nu Tarjeta (física)").as_deref(), Some("nu_card"));
        assert_eq!(code("Tarjeta Nu").as_deref(), Some("nu_card"));
        assert_eq!(code("Crédito de Nu").as_deref(), Some("nu_card"));
        assert_eq!(code("Nu Cuenta").as_deref(), Some("nu_account"));
        assert_eq!(code("Mi NEQUI").as_deref(), Some("wallet"));
        for other in ["Nu CDT", "CDT Nu cuenta", "New account", "Nuevo crédito", ""] {
            assert_eq!(code(other), None, "{other}");
        }
    }

    #[test]
    fn a_statement_dated_the_day_after_moves_the_cutoff() {
        let same = CardStyle::default().terms(30, 10);
        assert_eq!((same.cutoff_day, same.includes_cutoff_day), (30, true));
        assert_eq!(same.interest_method, InterestMethod::Daily);
        let after = CardStyle { includes_cutoff_day: false, ..CardStyle::default() };
        assert_eq!((after.terms(19, 3).cutoff_day, after.terms(31, 3).cutoff_day), (20, 1));
    }
}
