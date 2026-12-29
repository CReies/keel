use super::{GoalData, GoalKind, GoalShare, NewGoal};
use crate::accounts::AccountBalances;
use crate::error::AppResult;
use crate::region::RegionReads;
use crate::summary::SummaryReads;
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
    fn has_goal(&self, id: &str) -> AppResult<bool>;
    fn purchase(&self, id: &str) -> AppResult<Option<(Date, String)>>;
    fn cost(&self, id: &str) -> AppResult<Option<i64>>;
}

pub trait GoalWrites {
    fn insert_goal(&self, id: &str, name: &str, d: &NewGoal, now: i64) -> AppResult<()>;
    fn edit_goal(&self, id: &str, name: &str, d: &GoalData) -> AppResult<()>;
    fn replace_milestones(&self, id: &str, values: &[i64]) -> AppResult<()>;
    fn replace_shares(&self, id: &str, shares: &[GoalShare]) -> AppResult<()>;
    fn finish_goal(
        &self,
        id: &str,
        date: Date,
        saved: i64,
        purchase_id: Option<&str>,
        recorded: bool,
    ) -> AppResult<()>;
    fn cancel_purchase(&self, tx: &str, now: i64) -> AppResult<()>;
    fn reopen_goal(&self, id: &str) -> AppResult<()>;
    fn release_share(&self, id: &str, account: &str) -> AppResult<()>;
    fn remove_goal(&self, id: &str) -> AppResult<()>;
}

pub trait GoalBook: GoalReads + GoalWrites + AccountBalances + SummaryReads + RegionReads {}
impl<S: GoalReads + GoalWrites + AccountBalances + SummaryReads + RegionReads + ?Sized> GoalBook
    for S
{
}
