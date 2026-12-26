//! From the transactions of a card to its cutoffs.

use super::{CardCutoff, CardSettings, RealStatement, stored_date};
use crate::error::{ApiError, ApiResult};
use crate::sqlite::cards::read_detail;
use jiff::{ToSpan, civil::Date};
use keel_domain::cards::{
    Bill, CardNature, CardRates, CardTerms, Event, MissingRate, Plan, RealBill, State,
};
use keel_domain::money::rate::Rate;
use keel_domain::statements::CardLine;
use keel_domain::transactions::TransactionKind;
use rusqlite::Connection;
use std::collections::{HashMap, HashSet};

/// A real statement as it was saved.
pub struct Saved {
    pub from: Option<Date>,
    pub cutoff: Date,
    real: RealStatement,
    /// With the transaction each line stands for. Empty if it was typed by hand.
    lines: Vec<(Option<String>, CardLine)>,
}

impl Saved {
    fn covers(&self, date: Date) -> bool {
        !self.lines.is_empty() && date <= self.cutoff && self.from.is_none_or(|f| f <= date)
    }

    fn plans(&self) -> Vec<Plan> {
        self.lines
            .iter()
            .enumerate()
            // Interest and fees come from the totals: the list repeats those already paid.
            .filter(|(_, (_, l))| {
                matches!(l.row.nature, Some(CardNature::Purchase | CardNature::Advance))
                    && l.billed + l.remaining > 0
            })
            .map(|(i, (id, l))| {
                let id = id.clone().unwrap_or_else(|| line_id(i));
                let nature = l.row.nature.unwrap_or(CardNature::Purchase);
                let mut e = Event::new(&id, l.row.date, nature, l.row.amount.abs());
                e.installments = l.installments;
                e.rate = l.monthly_rate.filter(|r| !r.is_zero()).map(Rate::from_monthly);
                e.with_interest = e.rate.is_some();
                Plan::from_statement(&e, l.installment, l.billed, l.remaining)
            })
            .collect()
    }
}

/// Of a purchase that only the statement knows.
fn line_id(position: usize) -> String {
    format!("line-{position}")
}

/// Every statement repeats a purchase that is still being paid. If the bank dates it far from its
/// transaction only the first one found it, and the next ones follow that one.
fn follow_purchases(statements: &mut [Saved]) {
    let mut known: Vec<(Date, i64, String)> = vec![];
    for s in statements {
        let mut used: HashSet<String> = s.lines.iter().filter_map(|(tx, _)| tx.clone()).collect();
        for (tx, l) in &mut s.lines {
            if tx.is_none() && !l.is_new {
                let same = known.iter().find(|(date, amount, id)| {
                    (*date, *amount) == (l.row.date, l.row.amount) && !used.contains(id)
                });
                *tx = same.map(|(_, _, id)| id.clone());
                used.extend(tx.clone());
            }
            if let Some(id) = tx
                && !known.iter().any(|(_, _, x)| x == id)
            {
                known.push((l.row.date, l.row.amount, id.clone()));
            }
        }
    }
}

pub struct Ledger<'a> {
    settings: &'a CardSettings,
    /// In order.
    events: Vec<Event>,
    statements: Vec<Saved>,
    pub descriptions: HashMap<String, String>,
}

/// A cutoff that already passed.
pub struct Closed {
    bill: Bill,
    real: Option<RealStatement>,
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

    pub fn into_view(self) -> CardCutoff {
        CardCutoff { bill: self.bill, real: self.real, unrecorded: self.unrecorded.iter().sum() }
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
        let next =
            keel_domain::cards::next_bill(&mut state, terms, rates, self.today, &self.future);
        next.missing_rates
    }
}

impl<'a> Ledger<'a> {
    pub fn load(c: &Connection, id: &str, settings: &'a CardSettings) -> ApiResult<Self> {
        let mut statements = load_statements(c, id)?;
        follow_purchases(&mut statements);
        // The day the bank counted each transaction, which may not be its own.
        let mut counted: HashMap<&str, Date> = HashMap::new();
        for s in &statements {
            for (tx, l) in s.lines.iter().filter(|(_, l)| l.is_new) {
                if let Some(tx) = tx {
                    let from = s.from.unwrap_or(l.row.date).min(s.cutoff);
                    let date = l.row.date.clamp(from, s.cutoff);
                    counted.entry(tx).or_insert(date);
                }
            }
        }
        // Of those without a transaction. The last statement is the one that counts.
        let mut descriptions: HashMap<String, String> = statements
            .iter()
            .flat_map(|s| s.lines.iter().enumerate())
            .filter(|(_, (tx, _))| tx.is_none())
            .map(|(i, (_, l))| (line_id(i), l.row.description.clone()))
            .collect();
        let mut events = vec![];
        let mut s = c.prepare_cached(
            "SELECT m.id, max(coalesce(p.date, m.date)), sum(p.amount), m.kind, m.description,
                    d.nature, d.installments, d.with_interest, d.annual_rate, d.target_id
             FROM entries p JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
             LEFT JOIN card_details d ON d.transaction_id = m.id
             WHERE p.account_id = ?1 GROUP BY m.id HAVING sum(p.amount) <> 0 ORDER BY 2, m.id",
        )?;
        let mut rows = s.query([id])?;
        while let Some(f) = rows.next()? {
            let (tx, date): (String, String) = (f.get(0)?, f.get(1)?);
            let (amount, kind): (i64, String) = (f.get(2)?, f.get(3)?);
            let kind = TransactionKind::from_code(&kind);
            let is_credit = amount > 0;
            let detail = match f.get_ref(5)? {
                rusqlite::types::ValueRef::Null => None,
                // The other side of a transfer between cards has the opposite meaning.
                _ => Some(read_detail(f, 5)?).filter(|d| d.nature.is_credit() == is_credit),
            };
            let nature =
                detail.as_ref().map_or_else(|| usual_nature(kind, is_credit), |d| d.nature);
            let mut e = Event::new(&tx, stored_date(&date)?, nature, amount.abs());
            match detail {
                Some(d) => {
                    e.installments = d.installments;
                    e.with_interest = d.with_interest;
                    e.rate = d.annual_rate;
                    e.target = d.target_id;
                }
                None => e.with_interest = nature == CardNature::Advance,
            }
            if let Some(day) = counted.get(tx.as_str()) {
                e.date = *day;
            } else if kind != Some(TransactionKind::Opening) {
                // The bank did not list it in the period of its date: it goes to the next one.
                while let Some(s) = statements.iter().find(|s| s.covers(e.date)) {
                    e.date = s.cutoff.saturating_add(1.day());
                }
            }
            descriptions.insert(tx, f.get(4)?);
            events.push(e);
        }
        events.sort_by_key(|e| (e.date, order_in_day(e.nature)));
        Ok(Self { settings, events, statements, descriptions })
    }

    /// Goes through every cutoff up to today.
    pub fn run(&self, today: Date) -> Run {
        let (terms, rates) = (&self.settings.terms, &self.settings.rates);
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
        if let Some(start) = first_event.into_iter().chain(first_statement).min() {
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
        }
        let events = take(today).to_vec();
        state.advance(terms, rates, &events, today);
        let future = self.events[done..].to_vec();
        Run { today, closed, state, future }
    }

    /// The real cutoff, if there is a statement for that period, or the one the terms give.
    fn cutoff_after(&self, last: Option<Date>, start: Date) -> (Date, Option<&Saved>) {
        let expected = last.map_or_else(
            || self.settings.terms.cutoff_from(start),
            |d| self.settings.terms.cutoff_after(d),
        );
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

fn usual_nature(kind: Option<TransactionKind>, is_credit: bool) -> CardNature {
    match (kind, is_credit) {
        (Some(TransactionKind::Transfer), false) => CardNature::Advance,
        (_, false) => CardNature::Purchase,
        (Some(TransactionKind::Expense | TransactionKind::Income), true) => CardNature::Refund,
        (_, true) => CardNature::Payment,
    }
}

fn load_statements(c: &Connection, id: &str) -> ApiResult<Vec<Saved>> {
    let mut s = c.prepare_cached(
        "SELECT from_date, cutoff, due, minimum, total, alternative, interest, late_interest,
                import_id IS NOT NULL
         FROM card_statements WHERE account_id = ?1 ORDER BY cutoff",
    )?;
    let mut lines = c.prepare_cached(
        "SELECT transaction_id, line FROM card_lines
         WHERE account_id = ?1 AND cutoff = ?2 ORDER BY position",
    )?;
    let mut rows = s.query([id])?;
    let mut all = vec![];
    while let Some(f) = rows.next()? {
        let (from, cutoff, due): (Option<String>, String, String) =
            (f.get(0)?, f.get(1)?, f.get(2)?);
        let stored: Vec<(Option<String>, String)> = lines
            .query_map([id, &cutoff], |x| Ok((x.get(0)?, x.get(1)?)))?
            .collect::<Result<_, _>>()?;
        let lines = stored
            .into_iter()
            .map(|(tx, line)| {
                let line =
                    serde_json::from_str(&line).map_err(|e| ApiError::Internal(e.to_string()))?;
                Ok((tx, line))
            })
            .collect::<ApiResult<_>>()?;
        all.push(Saved {
            from: from.as_deref().map(stored_date).transpose()?,
            cutoff: stored_date(&cutoff)?,
            real: RealStatement {
                due: stored_date(&due)?,
                minimum: f.get(3)?,
                total: f.get(4)?,
                alternative: f.get(5)?,
                interest: f.get(6)?,
                late_interest: f.get(7)?,
                imported: f.get(8)?,
                follows_gap: false,
            },
            lines,
        });
    }
    Ok(all)
}
