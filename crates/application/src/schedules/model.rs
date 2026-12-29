use super::occurrences::{Candidate, Issue, Mismatch};
use jiff::civil::Date;
use keel_domain::money::Currency;
use keel_domain::schedules::{Agenda, Price, PriceIncrease, Recurrence, price_on};
use keel_domain::transactions::TransactionKind;
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export, export_to = "schedules/")]
pub enum ScheduleStatus {
    Active,
    Paused,
    Cancelled,
}

impl ScheduleStatus {
    pub fn code(self) -> &'static str {
        match self {
            Self::Active => "active",
            Self::Paused => "paused",
            Self::Cancelled => "cancelled",
        }
    }

    pub fn from_code(code: &str) -> Option<Self> {
        [Self::Active, Self::Paused, Self::Cancelled].into_iter().find(|s| s.code() == code)
    }
}

#[derive(Debug, Clone, Deserialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct ScheduleData {
    pub name: String,
    pub kind: TransactionKind,
    pub account_id: String,
    pub to_account_id: Option<String>,
    pub category_id: Option<String>,
    pub charges_gmf: bool,
    pub subscription: bool,
    /// Recorded on its day without asking.
    pub automatic: bool,
    pub recurrence: Recurrence,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct NewSchedule {
    /// Created by the device. Repeating the request does not duplicate it.
    pub id: String,
    pub amount: i64,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: ScheduleData,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct ScheduleEdit {
    pub version: i64,
    #[serde(flatten)]
    #[ts(flatten)]
    pub data: ScheduleData,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct PriceInput {
    pub version: i64,
    #[ts(type = "string")]
    pub from: Date,
    pub amount: i64,
}

#[derive(Debug, Deserialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct StatusInput {
    pub version: i64,
    pub status: ScheduleStatus,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct Schedule {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub kind: TransactionKind,
    pub account_id: String,
    pub to_account_id: Option<String>,
    pub category_id: Option<String>,
    pub charges_gmf: bool,
    pub subscription: bool,
    pub automatic: bool,
    pub recurrence: Recurrence,
    pub status: ScheduleStatus,
    #[ts(type = "string | null")]
    pub stopped_from: Option<Date>,
    pub currency: Currency,
    /// It is charged to a credit card: it is paid later, with the card.
    pub on_card: bool,
    /// The price of the next date or, if there is none, the last one.
    pub amount: i64,
    /// Dates that arrived and wait for an answer.
    pub pending: Vec<PendingOccurrence>,
    pub next: Option<NextOccurrence>,
    /// Active, but with no dates left.
    pub finished: bool,
    /// Only if it is recent or yet to come.
    pub increase: Option<PriceIncrease>,
    pub mismatch: Option<Mismatch>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct NextOccurrence {
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct PendingOccurrence {
    #[ts(type = "string")]
    pub date: Date,
    pub amount: i64,
    /// Why an automatic one was not recorded on its own.
    pub issue: Option<Issue>,
    /// A transaction that seems to be this one.
    pub candidate: Option<Candidate>,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct ScheduleList {
    pub schedules: Vec<Schedule>,
    pub totals: Vec<ScheduleTotal>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "schedules/")]
pub enum ScheduleGroup {
    Subscriptions,
    Payments,
    Income,
}

/// What the active ones add up to, spread over the year. Transfers are not counted.
#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct ScheduleTotal {
    pub group: ScheduleGroup,
    pub currency: Currency,
    pub count: usize,
    pub monthly: i64,
    pub yearly: i64,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct ScheduleDetail {
    pub schedule: Schedule,
    /// From the most recent to the oldest.
    pub prices: Vec<Price>,
    pub history: Vec<PastOccurrence>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "schedules/")]
pub enum OccurrenceStatus {
    Recorded,
    /// The transaction already existed.
    Linked,
    Skipped,
    /// It fell while it was paused.
    Paused,
    /// Its transaction was deleted afterwards.
    Deleted,
}

#[derive(Debug, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct PastOccurrence {
    #[ts(type = "string")]
    pub date: Date,
    pub status: OccurrenceStatus,
    pub transaction_id: Option<String>,
    /// What the transaction says today.
    pub amount: Option<i64>,
}

/// A schedule as it is stored.
pub struct Stored {
    pub id: String,
    pub version: i64,
    pub name: String,
    pub kind: TransactionKind,
    pub account_id: String,
    pub to_account_id: Option<String>,
    pub category_id: Option<String>,
    pub charges_gmf: bool,
    pub subscription: bool,
    pub automatic_from: Option<Date>,
    pub recurrence: Recurrence,
    pub status: ScheduleStatus,
    pub stopped_from: Option<Date>,
    pub currency: Currency,
    pub on_card: bool,
    pub prices: Vec<Price>,
    pub resolved: BTreeSet<Date>,
}

impl Stored {
    pub fn agenda(&self) -> Agenda<'_> {
        Agenda {
            recurrence: &self.recurrence,
            resolved: &self.resolved,
            stopped_from: self.stopped_from,
        }
    }

    pub fn price(&self, date: Date) -> i64 {
        price_on(&self.prices, date).unwrap_or(0)
    }

    /// Nothing before this one can change anymore.
    pub fn last_resolved(&self) -> Option<Date> {
        self.resolved.last().copied()
    }
}
