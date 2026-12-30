//! Inside the browser there are no plugins yet: nobody recognizes a statement nor brings a price.

use crate::error::ApiResult;
use crate::import::statements::StatementText;
use keel_domain::banks::Banks;
use keel_domain::investments::platforms::Platforms;
use keel_domain::investments::statement::InvestmentStatement;
use keel_domain::statements::Statement;

#[derive(Clone)]
pub struct Shelf;

pub enum Found {
    Bank(Statement),
    Platform(InvestmentStatement),
}

pub type Read = Vec<Option<Found>>;

#[allow(clippy::unused_async)]
impl Shelf {
    pub async fn banks(&self) -> ApiResult<Banks> {
        Ok(Banks(vec![]))
    }

    pub async fn platforms(&self) -> ApiResult<Platforms> {
        Ok(Platforms(vec![]))
    }

    pub async fn has_prices(&self, _plugin: &str) -> ApiResult<bool> {
        Ok(false)
    }

    pub async fn read(&self, texts: Vec<StatementText>) -> ApiResult<(Vec<StatementText>, Read)> {
        let read = texts.iter().map(|_| None).collect();
        Ok((texts, read))
    }
}
