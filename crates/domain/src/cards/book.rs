//! From the transactions of a card to its cutoffs.

use crate::cards::{
    Bill, CardNature, CardRates, CardTerms, Event, MissingRate, Plan, RealBill, State,
};
use crate::money::rate::Rate;
use crate::statements::CardLine;
use crate::transactions::TransactionKind;
use jiff::{ToSpan, civil::Date};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use ts_rs::TS;
#[derive(Debug, Clone, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct RealStatement {
    #[ts(type = "string")]
    pub due: Date,
    pub minimum: i64,
    pub total: i64,
    pub alternative: Option<i64>,
    pub interest: i64,
    pub late_interest: i64,
    pub imported: bool,
    /// The statement before this one is missing, so the calculation starts from less.
    pub follows_gap: bool,
}

/// What a transaction means for its card.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardDetail {
    pub nature: CardNature,
    pub installments: u32,
    pub with_interest: bool,
    /// Effective annual. Without it, that of the card on the day of the purchase.
    pub annual_rate: Option<Rate>,
    /// The purchase a payment or refund goes to.
    pub target_id: Option<String>,
}

mod entries;
pub use entries::{Movement, Saved};
use entries::{counted_dates, follow_purchases, line_id};
pub struct Ledger<'a> {
    terms: &'a CardTerms,
    rates: &'a CardRates,
    /// In order.
    events: Vec<Event>,
    statements: Vec<Saved>,
    pub descriptions: HashMap<String, String>,
}

/// A cutoff that already passed.
pub struct Closed {
    pub bill: Bill,
    pub real: Option<RealStatement>,
    /// Interest, late interest and fees without a transaction, in that order.
    pub unrecorded: [i64; 3],
}

impl Closed {
    pub fn cutoff(&self) -> Date {
        self.bill.cutoff
    }

    pub fn due(&self) -> Date {
        self.real.as_ref().map_or(self.bill.due, |r| r.due)
    }
}

pub struct Run {
    pub today: Date,
    /// From the oldest.
    pub closed: Vec<Closed>,
    /// As of today.
    pub state: State,
    /// Recorded with a date after today.
    pub future: Vec<Event>,
}

impl Run {
    /// The rates without which something cannot be calculated from now on.
    pub fn missing_rates(&self, terms: &CardTerms, rates: &CardRates) -> Vec<MissingRate> {
        let mut state = self.state.clone();
        let next = crate::cards::next_bill(&mut state, terms, rates, self.today, &self.future);
        next.missing_rates
    }
}

impl<'a> Ledger<'a> {
    pub fn new(
        terms: &'a CardTerms,
        rates: &'a CardRates,
        movements: Vec<Movement>,
        mut statements: Vec<Saved>,
    ) -> Self {
        follow_purchases(&mut statements);
        let counted = counted_dates(&statements);
        // Of those without a transaction. The last statement is the one that counts.
        let mut descriptions: HashMap<String, String> = statements
            .iter()
            .flat_map(|s| s.lines.iter().enumerate())
            .filter(|(_, (tx, _))| tx.is_none())
            .map(|(i, (_, l))| (line_id(i), l.row.description.clone()))
            .collect();
        let mut events = vec![];
        for movement in movements {
            events.push(movement.event(&counted, &statements));
            descriptions.insert(movement.id, movement.description);
        }
        events.sort_by_key(|e| (e.date, order_in_day(e.nature)));
        Self { terms, rates, events, statements, descriptions }
    }
    /// Goes through every cutoff up to today.
    pub fn run(&self, today: Date) -> Run {
        let (terms, rates) = (self.terms, self.rates);
        let first_event = self.events.first().map(|e| e.date);
        let first_statement = self.statements.first().map(|s| s.from.unwrap_or(s.cutoff));
        let mut state = State::default();
        let mut closed: Vec<Closed> = vec![];
        let mut done = 0;
        let mut take = |until: Date| {
            let start = done;
            done += self.events[start..].iter().take_while(|e| e.date <= until).count();
            &self.events[start..done]
        };
        let Some(start) = first_event.into_iter().chain(first_statement).min() else {
            return Run { today, closed, state, future: Vec::new() };
        };
        loop {
            let (cutoff, saved) = self.cutoff_after(state.last_cutoff, start);
            if cutoff > today || (cutoff == today && saved.is_none()) {
                break;
            }
            let events = take(cutoff);
            if saved.is_some() {
                // The calculation does not look at the interest the bank charged: it is
                // compared with it.
                let own: Vec<Event> =
                    events.iter().filter(|e| order_in_day(e.nature) < 2).cloned().collect();
                state.advance(terms, rates, &own, cutoff);
                // From here on the real statement replaces everything before it.
                closed.iter_mut().for_each(|c| c.unrecorded = [0; 3]);
            } else {
                state.advance(terms, rates, events, cutoff);
            }
            let follows_gap = closed.last().is_some_and(|c| c.real.is_none());
            let bill = state.close(terms, rates, cutoff);
            closed.push(close(&mut state, terms, bill, saved, events, follows_gap));
        }
        let events = take(today).to_vec();
        state.advance(terms, rates, &events, today);
        let future = self.events[done..].to_vec();
        Run { today, closed, state, future }
    }

    /// The real cutoff, if there is a statement for that period, or the one the terms give.
    fn cutoff_after(&self, last: Option<Date>, start: Date) -> (Date, Option<&Saved>) {
        let expected =
            last.map_or_else(|| self.terms.cutoff_from(start), |d| self.terms.cutoff_after(d));
        let saved = self.statements.iter().find(|s| last.is_none_or(|d| s.cutoff > d));
        // Typed by hand it has no start: it is of this period if it ends near the expected day.
        let is_this_one = |s: &&Saved| match s.from {
            Some(from) => from <= expected,
            None => s.cutoff <= expected.saturating_add(12.days()),
        };
        match saved.filter(is_this_one) {
            Some(s) => (s.cutoff, Some(s)),
            None => (expected, None),
        }
    }
}

fn close(
    state: &mut State,
    terms: &CardTerms,
    bill: Bill,
    saved: Option<&Saved>,
    events: &[Event],
    follows_gap: bool,
) -> Closed {
    let calculated = [bill.unrecorded_interest, bill.unrecorded_late, bill.unrecorded_fee];
    let Some(saved) = saved else { return Closed { bill, real: None, unrecorded: calculated } };
    let mut real = saved.real.clone();
    real.follows_gap = follows_gap;
    state.correct(
        terms,
        &RealBill {
            cutoff: saved.cutoff,
            due: real.due,
            minimum: real.minimum,
            total: real.total,
            interest: real.interest,
            late_interest: real.late_interest,
            plans: saved.plans(),
        },
    );
    let recorded =
        |nature| -> i64 { events.iter().filter(|e| e.nature == nature).map(|e| e.amount).sum() };
    // A statement with its rows already brought its interest and fees.
    let unrecorded = if saved.lines.is_empty() {
        [
            (real.interest - recorded(CardNature::Interest)).max(0),
            (real.late_interest - recorded(CardNature::LateInterest)).max(0),
            calculated[2],
        ]
    } else {
        [0; 3]
    };
    Closed { bill, real: Some(real), unrecorded }
}

/// Payments cover what was bought that day. Interest is charged when the day ends.
fn order_in_day(nature: CardNature) -> u8 {
    match nature {
        CardNature::Interest | CardNature::LateInterest => 2,
        n => n.is_credit().into(),
    }
}
