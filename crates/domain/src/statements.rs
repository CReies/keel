//! What a bank statement says, whoever read it. The readers of each bank are plugins.
//!
//! Every statement carries its final balance. Whatever the rows cannot explain is left in
//! `unexplained`, so an incomplete reading is never taken as good.

pub mod reading;

use crate::cards::CardNature;
use crate::money::rate::Rate;
use jiff::civil::Date;
use serde::{Deserialize, Deserializer, Serialize, de::Error};
use ts_rs::TS;

/// The code of a product of a bank, such as `nequi`. It links an account with its statements, so it
/// never changes.
#[derive(Debug, Clone, PartialEq, Eq, Hash, PartialOrd, Ord, Serialize, TS)]
#[ts(export, export_to = "import/", type = "string")]
pub struct Product(String);

impl Product {
    const MAX: usize = 40;

    pub fn parse(code: &str) -> Option<Self> {
        let known = |b: u8| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'_';
        let valid = (1..=Self::MAX).contains(&code.len()) && code.bytes().all(known);
        valid.then(|| Self(code.to_owned()))
    }

    pub fn code(&self) -> &str {
        &self.0
    }
}

impl<'de> Deserialize<'de> for Product {
    fn deserialize<D: Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        let text = String::deserialize(d)?;
        Self::parse(&text).ok_or_else(|| D::Error::custom("invalid product code"))
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct Row {
    #[ts(type = "string")]
    pub date: Date,
    pub description: String,
    /// Signed the way it affects the account.
    pub amount: i64,
    /// Only in the rows of a card.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[ts(optional)]
    pub nature: Option<CardNature>,
}

/// What a card statement says besides its rows. It rules over anything calculated.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct CardStatement {
    #[ts(type = "string")]
    pub from: Date,
    /// The last day it includes.
    #[ts(type = "string")]
    pub to: Date,
    #[ts(type = "string")]
    pub due: Date,
    pub minimum: i64,
    /// Negative if the balance is in favor.
    pub total: i64,
    /// The least that avoids late interest, if the bank offers it.
    pub alternative: Option<i64>,
    pub interest: i64,
    pub late_interest: i64,
    pub credit_limit: Option<i64>,
    pub last4: Option<String>,
    pub lines: Vec<CardLine>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct CardLine {
    #[serde(flatten)]
    #[ts(flatten)]
    pub row: Row,
    /// First seen in this statement. Otherwise it is a purchase still being paid.
    pub is_new: bool,
    /// Capital charged in this cutoff and capital left for the next ones.
    pub billed: i64,
    pub remaining: i64,
    pub installment: u32,
    pub installments: u32,
    /// Monthly, as printed.
    pub monthly_rate: Option<Rate>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "import/")]
pub struct Statement {
    pub product: Product,
    #[ts(type = "string")]
    pub from: Date,
    #[ts(type = "string")]
    pub to: Date,
    /// Negative for a card: what is owed.
    pub final_balance: i64,
    /// Of a card, only those that are new in this statement.
    pub rows: Vec<Row>,
    /// Final balance the rows do not explain. Zero if the reading is complete.
    pub unexplained: i64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[ts(optional)]
    pub card: Option<CardStatement>,
}

impl Statement {
    pub fn opening_balance(&self) -> i64 {
        self.final_balance - self.unexplained - self.rows.iter().map(|f| f.amount).sum::<i64>()
    }
}

/// Sorts the statements of a product and keeps one per period: the most complete.
pub fn sort(mut statements: Vec<Statement>) -> Vec<Statement> {
    statements.sort_by_key(|e| (e.from, e.unexplained != 0, std::cmp::Reverse(e.to)));
    statements.dedup_by_key(|e| e.from);
    statements
}

/// Periods with a missing statement in between: one balance does not carry into the next.
pub fn gaps(statements: &[Statement]) -> Vec<(Date, Date)> {
    statements
        .windows(2)
        .filter(|p| !p[1].rows.is_empty() && p[0].final_balance != p[1].opening_balance())
        .map(|p| (p[0].to, p[1].from))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    #[test]
    fn keeps_one_statement_per_period_and_detects_gaps() {
        let e = |month: i8, initial: i64, amount: i64, unexplained: i64| Statement {
            product: Product::parse("wallet").unwrap(),
            from: date(2027, month, 1),
            to: date(2027, month, 1).last_of_month(),
            final_balance: initial + amount + unexplained,
            rows: vec![Row {
                date: date(2027, month, 2),
                description: "x".into(),
                amount,
                nature: None,
            }],
            unexplained,
            card: None,
        };
        let l = sort(vec![e(2, 100, 50, 0), e(1, 0, 90, 10), e(1, 0, 100, 0), e(4, 900, 1, 0)]);
        assert_eq!(l.iter().map(|e| e.from.month()).collect::<Vec<_>>(), [1, 2, 4]);
        assert_eq!(l[0].unexplained, 0);
        assert_eq!(gaps(&l), [(date(2027, 2, 28), date(2027, 4, 1))]);
    }

    #[test]
    fn a_code_is_short_and_plain() {
        assert_eq!(Product::parse("nu_card").unwrap().code(), "nu_card");
        for bad in ["", "Nu", "nu card", "ñu", "a".repeat(41).as_str()] {
            assert_eq!(Product::parse(bad), None, "{bad}");
        }
    }
}
