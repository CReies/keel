use super::{GoalKind, GoalShare};
use crate::error::AppResult;
use jiff::civil::Date;
use keel_domain::money::Currency;

pub struct Stored {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub kind: GoalKind,
    pub currency: Currency,
    pub target: i64,
    pub months: Option<i64>,
    pub deadline: Option<Date>,
    pub closed_on: Option<Date>,
    pub closed_amount: Option<i64>,
    pub transaction_id: Option<String>,
    pub recorded: bool,
    pub shares: Vec<GoalShare>,
    pub milestones: Vec<i64>,
}

pub trait GoalReads {
    /// The emergency fund takes first, then what has the nearest date, then the oldest.
    fn goals(&self) -> AppResult<Vec<Stored>>;
    fn cost(&self, id: &str) -> AppResult<Option<i64>>;
}
