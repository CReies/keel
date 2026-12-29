//! Where each person lives and how they count: the country, the main currency, the time zone, how
//! the numbers are written and the tax that the banks charge on each transaction.

mod countries;

use self::countries::{COUNTRIES, Country, propose};
use crate::categories::{CategoryWrites, GMF};
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::check_name;
use jiff::tz::TimeZone;
use keel_domain::money::{Currency, rate::Rate};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

const MAX_TAX: &str = "100";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "region/")]
pub enum NumberStyle {
    /// `1.234,56`
    Comma,
    /// `1,234.56`
    Point,
    /// `1 234,56`
    Space,
}

impl NumberStyle {
    pub fn thousands(self) -> char {
        match self {
            Self::Comma => '.',
            Self::Point => ',',
            Self::Space => '\u{a0}',
        }
    }

    pub fn decimal(self) -> char {
        if self == Self::Point { '.' } else { ',' }
    }
}

/// What the banks charge on what leaves an account, such as the 4x1000 of Colombia.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "region/")]
pub struct TransactionTax {
    pub name: String,
    /// In percent.
    pub percent: Rate,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "region/")]
pub struct Region {
    /// Two letters, of one of the countries Keel knows. Empty for any other.
    pub country: Option<String>,
    /// The one the totals add up to.
    pub currency: Currency,
    pub zone: String,
    pub numbers: NumberStyle,
    pub tax: Option<TransactionTax>,
}

impl Default for Region {
    /// Where everyone was before there was a choice.
    fn default() -> Self {
        COUNTRIES[0].region()
    }
}

impl Region {
    /// The currency of the accounts that pay the tax: the one of the country, whichever the main one is.
    pub fn tax_currency(&self) -> Currency {
        let country = COUNTRIES.iter().find(|c| Some(c.code) == self.country.as_deref());
        country.map_or(self.currency, |c| c.currency)
    }

    /// How much an account in this currency pays for each transaction, if anything.
    pub fn tax_on(&self, currency: Currency) -> Option<Rate> {
        self.tax.as_ref().filter(|_| currency == self.tax_currency()).map(|t| t.percent)
    }

    /// `$ 25.000`, with cents only if there are any.
    pub fn money(&self, cents: i64, currency: Currency) -> String {
        let sign = currency.sign_beside(self.currency);
        format!("{sign} {}", self.number(currency.round(cents)))
    }

    /// The amount without its sign, grouped as this person reads it.
    pub fn number(&self, cents: i64) -> String {
        let n = cents.unsigned_abs();
        let digits = (n / 100).to_string();
        let mut whole = String::new();
        for (i, d) in digits.chars().enumerate() {
            if i > 0 && (digits.len() - i).is_multiple_of(3) {
                whole.push(self.numbers.thousands());
            }
            whole.push(d);
        }
        if n.is_multiple_of(100) {
            whole
        } else {
            format!("{whole}{}{:02}", self.numbers.decimal(), n % 100)
        }
    }

    fn check(mut self) -> AppResult<Self> {
        let invalid = || AppError::Invalid(ErrorCode::InvalidData);
        if let Some(code) = &self.country
            && !COUNTRIES.iter().any(|c| c.code == code)
        {
            return Err(invalid());
        }
        TimeZone::get(&self.zone).map_err(|_| invalid())?;
        if let Some(tax) = &mut self.tax {
            tax.name = check_name(&tax.name)?;
            if tax.percent.is_zero() || Rate::parse(MAX_TAX).is_some_and(|max| tax.percent > max) {
                return Err(AppError::Invalid(ErrorCode::InvalidTax));
            }
        }
        Ok(self)
    }
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "region/")]
pub struct RegionView {
    /// Whether the person said it. Until then it is only a guess.
    pub chosen: bool,
    pub region: Region,
    pub tax_currency: Currency,
}

/// What a country brings, to fill everything in at once.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "region/")]
pub struct CountryOption {
    pub region: Region,
    pub zones: Vec<&'static str>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "region/")]
pub struct RegionOptions {
    /// What fits the device that asks.
    pub proposal: Region,
    pub countries: Vec<CountryOption>,
    pub currencies: &'static [Currency],
}

#[derive(Debug, Default, Deserialize)]
pub struct DeviceQuery {
    #[serde(default)]
    pub zone: String,
    /// Such as `es-CO`.
    #[serde(default)]
    pub language: String,
}

pub trait RegionReads {
    /// Empty until the person says it.
    fn chosen_region(&self) -> AppResult<Option<Region>>;

    fn region(&self) -> AppResult<Region> {
        Ok(self.chosen_region()?.unwrap_or_default())
    }
}

pub trait RegionWrites {
    fn save_region(&self, region: &Region) -> AppResult<()>;
}

pub fn show(s: &(impl RegionReads + ?Sized)) -> AppResult<RegionView> {
    let region = s.chosen_region()?;
    let chosen = region.is_some();
    let region = region.unwrap_or_default();
    Ok(RegionView { chosen, tax_currency: region.tax_currency(), region })
}

/// What was already recorded stays as it is, also the tax it paid.
pub fn save(
    s: &(impl RegionReads + RegionWrites + CategoryWrites + ?Sized),
    region: Region,
) -> AppResult<RegionView> {
    let region = region.check()?;
    s.save_region(&region)?;
    name_tax(s, &region)?;
    show(s)
}

/// The category of the tax is called like the tax.
pub fn name_tax(s: &(impl CategoryWrites + ?Sized), region: &Region) -> AppResult<()> {
    region.tax.as_ref().map_or(Ok(()), |tax| s.edit_category(GMF, &tax.name, false))
}

pub fn options(device: &DeviceQuery) -> RegionOptions {
    let option = |c: &Country| CountryOption { region: c.region(), zones: c.zones.to_vec() };
    RegionOptions {
        proposal: propose(device),
        countries: COUNTRIES.iter().map(option).collect(),
        currencies: Currency::ALL,
    }
}

#[cfg(test)]
#[allow(clippy::inconsistent_digit_grouping)]
mod tests;
