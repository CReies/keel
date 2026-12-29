//! Credit cards: what each cutoff bills, how payments are applied and what comes next.
//!
//! Everything that touches the card is a debit (purchase, advance, fee, interest) or a credit
//! (payment, refund). A `State` carries the debts from one cutoff to the next. When the real
//! statement is known, the state is corrected with its values: the bank rules.

use crate::money::divide_rounding;
use crate::money::rate::{DatedRate, Rate, in_force};
use jiff::{ToSpan, civil::Date};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "cards/")]
pub enum CardNature {
    Purchase,
    Advance,
    Fee,
    Interest,
    LateInterest,
    Payment,
    Refund,
}

impl CardNature {
    const ALL: [Self; 7] = [
        Self::Purchase,
        Self::Advance,
        Self::Fee,
        Self::Interest,
        Self::LateInterest,
        Self::Payment,
        Self::Refund,
    ];

    pub fn code(self) -> &'static str {
        match self {
            Self::Purchase => "purchase",
            Self::Advance => "advance",
            Self::Fee => "fee",
            Self::Interest => "interest",
            Self::LateInterest => "late_interest",
            Self::Payment => "payment",
            Self::Refund => "refund",
        }
    }

    pub fn from_code(code: &str) -> Option<Self> {
        Self::ALL.into_iter().find(|n| n.code() == code)
    }

    pub fn is_credit(self) -> bool {
        matches!(self, Self::Payment | Self::Refund)
    }

    /// Interest and fees are paid before any capital.
    fn is_cost(self) -> bool {
        matches!(self, Self::Fee | Self::Interest | Self::LateInterest)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(tag = "rule", content = "value", rename_all = "snake_case")]
#[ts(export, export_to = "cards/")]
pub enum PaymentRule {
    /// The first such day of the month after the cutoff.
    DayOfMonth(i8),
    DaysAfter(i16),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "cards/")]
pub enum InterestMethod {
    /// A whole month on the pending capital, rounded to the peso.
    Monthly,
    /// Day by day, from the day of the purchase, rounded to the cent.
    Daily,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "cards/")]
pub enum ExcessPolicy {
    /// Shortens the term: the last installments are paid first.
    LastInstallments,
    /// Pays the oldest purchase first and lowers the installments it has left.
    OldestPurchase,
}

/// What changes from one bank to another.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardTerms {
    pub cutoff_day: i8,
    /// Whether a purchase made on the cutoff day enters that cutoff.
    pub includes_cutoff_day: bool,
    pub payment: PaymentRule,
    pub monthly_fee: i64,
    pub interest_method: InterestMethod,
    /// The interest of the first period is charged in the second cutoff.
    pub defers_first_interest: bool,
    /// The day of a payment still bears interest on what it pays. Only with daily interest.
    pub charges_payment_day: bool,
    pub excess: ExcessPolicy,
    /// Installments drop the fraction of a cent instead of rounding it.
    pub truncates_installments: bool,
    /// Percentage of the minimum that avoids late interest: the "alternative payment".
    pub alternative_percent: Option<u8>,
}

impl CardTerms {
    pub fn new(cutoff_day: i8, payment: PaymentRule) -> Self {
        Self {
            cutoff_day,
            includes_cutoff_day: true,
            payment,
            monthly_fee: 0,
            interest_method: InterestMethod::Monthly,
            defers_first_interest: false,
            charges_payment_day: false,
            excess: ExcessPolicy::LastInstallments,
            truncates_installments: false,
            alternative_percent: None,
        }
    }

    pub fn is_valid(&self) -> bool {
        let payment = match self.payment {
            PaymentRule::DayOfMonth(d) => (1..=31).contains(&d),
            PaymentRule::DaysAfter(d) => (1..=60).contains(&d),
        };
        payment
            && (1..=31).contains(&self.cutoff_day)
            && (0..=100_000_000_000).contains(&self.monthly_fee)
            && self.alternative_percent.is_none_or(|p| (1..=100).contains(&p))
    }

    /// The last day a period includes, in the month of `date`. Day 31 is the last of the month.
    fn cutoff_in(&self, date: Date) -> Date {
        let day = clamped(date, self.cutoff_day);
        if self.includes_cutoff_day { day } else { day.yesterday().unwrap_or(day) }
    }

    /// The first cutoff on or after a date.
    pub fn cutoff_from(&self, date: Date) -> Date {
        // Without the cutoff day itself, the period of the 1st ends in the previous month.
        let mut month = date.first_of_month();
        loop {
            let cutoff = self.cutoff_in(month);
            if cutoff >= date {
                return cutoff;
            }
            match month.checked_add(1.month()) {
                Ok(next) => month = next,
                Err(_) => return date,
            }
        }
    }

    /// Real cutoffs move a few days: the next one is never less than half a month away.
    pub fn cutoff_after(&self, previous: Date) -> Date {
        self.cutoff_from(previous.saturating_add(15.days()))
    }

    pub fn due_date(&self, cutoff: Date) -> Date {
        match self.payment {
            PaymentRule::DaysAfter(days) => cutoff.saturating_add(i32::from(days).days()),
            PaymentRule::DayOfMonth(day) => {
                let this_month = clamped(cutoff, day);
                if this_month > cutoff {
                    return this_month;
                }
                clamped(cutoff.first_of_month().saturating_add(1.month()), day)
            }
        }
    }

    fn installment(&self, amount: i64, count: u32) -> i64 {
        let count = i64::from(count.max(1));
        if self.truncates_installments {
            amount / count
        } else {
            cents(divide_rounding(amount.into(), count.into()))
        }
    }

    fn interest(&self, rate: Rate, daily_balances: i128) -> i64 {
        rate.days_of(daily_balances)
    }
}

fn clamped(month: Date, day: i8) -> Date {
    let last = month.last_of_month();
    Date::new(month.year(), month.month(), day.min(last.day())).unwrap_or(last)
}

fn cents(value: i128) -> i64 {
    i64::try_from(value).unwrap_or(i64::MAX)
}

/// Days from one date to another. Negative if they are the other way around.
fn days_between(from: Date, to: Date) -> i128 {
    crate::reconciliation::days(from, to).into()
}

/// The rates of the card over time. A purchase keeps the one of its day.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct CardRates {
    pub purchase: Vec<DatedRate>,
    /// Without one, that of purchases.
    pub advance: Vec<DatedRate>,
    pub late: Vec<DatedRate>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "cards/")]
pub enum MissingRate {
    Purchase,
    Late,
}

/// Something that happened on the card.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Event {
    pub id: String,
    pub date: Date,
    pub nature: CardNature,
    /// Always positive.
    pub amount: i64,
    pub installments: u32,
    pub with_interest: bool,
    /// Its own rate. Without it, that of the card on that day.
    pub rate: Option<Rate>,
    /// The purchase a payment or refund goes to.
    pub target: Option<String>,
}

impl Event {
    pub fn new(id: &str, date: Date, nature: CardNature, amount: i64) -> Self {
        Self {
            id: id.into(),
            date,
            nature,
            amount,
            installments: 1,
            with_interest: false,
            rate: None,
            target: None,
        }
    }
}

/// A debt and how much of it is left.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Plan {
    pub id: String,
    pub date: Date,
    pub nature: CardNature,
    pub amount: i64,
    pub installments: u32,
    /// Installments already billed.
    pub billed: u32,
    pub quota: i64,
    /// Capital no cutoff has billed yet.
    pub unbilled: i64,
    /// Billed, with time to pay it.
    pub due: i64,
    /// Billed and not paid on time.
    pub overdue: i64,
    pub with_interest: bool,
    pub rate: Option<Rate>,
    /// Interest of the first period, waiting for the second cutoff.
    pub deferred: i64,
    /// Capital owed each day of the period, added up.
    daily: i128,
}

impl Plan {
    pub fn pending(&self) -> i64 {
        self.unbilled + self.due + self.overdue
    }

    fn billed_pending(&self) -> i64 {
        self.due + self.overdue
    }

    fn bears_interest(&self) -> bool {
        match self.nature {
            CardNature::Advance => self.with_interest,
            CardNature::Purchase => self.with_interest && self.installments > 1,
            _ => false,
        }
    }

    fn installments_left(&self) -> u32 {
        self.installments.saturating_sub(self.billed)
    }

    fn pay(amount: &mut i64, debt: &mut i64) {
        let paid = (*amount).min(*debt).max(0);
        *amount -= paid;
        *debt -= paid;
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct State {
    /// The last day already counted.
    pub until: Option<Date>,
    pub last_cutoff: Option<Date>,
    pub due_date: Option<Date>,
    /// Minimum of the last cutoff and what has been paid since.
    pub minimum: i64,
    pub paid: i64,
    /// Paid beyond everything owed.
    pub credit: i64,
    pub plans: Vec<Plan>,
    /// Unpaid part of a minimum whose alternative payment was covered: it bears regular interest.
    rolled_daily: i128,
    rolled: bool,
    late_daily: i128,
    /// Interest or fees already recorded in the period, which replace the calculated ones.
    booked: Vec<(CardNature, i64)>,
}

/// What a cutoff charges, item by item. The items, less the credit, add up to the minimum.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct Breakdown {
    /// Purchases in a single installment.
    pub single: i64,
    /// Installment of the month of each deferred purchase.
    pub installments: i64,
    pub advances: i64,
    pub interest: i64,
    pub late_interest: i64,
    pub fees: i64,
    /// Left unpaid from earlier cutoffs.
    pub previous: i64,
    /// Balance in favor that lowers the minimum.
    pub credit: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct BilledPlan {
    pub id: String,
    pub installment: u32,
    pub installments: u32,
    pub capital: i64,
    pub interest: i64,
    /// Capital left for the next cutoffs.
    pub remaining: i64,
}

/// The statement of a cutoff, calculated.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct Bill {
    #[ts(type = "string | null")]
    pub from: Option<Date>,
    /// The last day it includes.
    #[ts(type = "string")]
    pub cutoff: Date,
    #[ts(type = "string")]
    pub due: Date,
    pub minimum: i64,
    /// The minimum plus the installments not billed yet, without future interest.
    pub total: i64,
    pub breakdown: Breakdown,
    pub plans: Vec<BilledPlan>,
    /// Calculated interest and fees that no transaction records yet.
    pub unrecorded_interest: i64,
    pub unrecorded_late: i64,
    pub unrecorded_fee: i64,
    pub missing_rates: Vec<MissingRate>,
}

/// The values of a real statement.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RealBill {
    pub cutoff: Date,
    pub due: Date,
    pub minimum: i64,
    pub total: i64,
    pub interest: i64,
    pub late_interest: i64,
    /// Empty if only the totals are known.
    pub plans: Vec<Plan>,
}

impl State {
    /// What is still owed of the last minimum.
    pub fn minimum_pending(&self) -> i64 {
        self.plans.iter().map(Plan::billed_pending).sum()
    }

    /// The cutoff in progress on a day.
    pub fn next_cutoff(&self, terms: &CardTerms, today: Date) -> Date {
        self.last_cutoff.map_or_else(
            || terms.cutoff_from(today),
            |last| terms.cutoff_after(last).max(terms.cutoff_from(today)),
        )
    }

    pub fn debt(&self) -> i64 {
        self.plans.iter().map(Plan::pending).sum::<i64>() - self.credit
    }

    /// Adds up the balance of each day up to the one before `date`.
    fn accrue(&mut self, date: Date) {
        let Some(until) = self.until else {
            self.until = date.yesterday().ok();
            return;
        };
        let days = days_between(until, date) - 1;
        if days <= 0 {
            return;
        }
        let overdue_total = if self.rolled { &mut self.rolled_daily } else { &mut self.late_daily };
        for p in &mut self.plans {
            if p.bears_interest() {
                p.daily += i128::from(p.unbilled + p.due) * days;
            }
            if !p.nature.is_cost() || p.nature == CardNature::Fee {
                *overdue_total += i128::from(p.overdue) * days;
            }
        }
        self.until = date.yesterday().ok();
    }

    /// Once the due date passes, what was billed and not paid is overdue.
    fn check_due(&mut self, terms: &CardTerms, date: Date) {
        let Some(due) = self.due_date.filter(|d| *d < date) else { return };
        self.accrue(due.tomorrow().unwrap_or(due));
        self.due_date = None;
        if self.minimum_pending() == 0 {
            return;
        }
        self.rolled = terms.alternative_percent.is_some_and(|percent| {
            i128::from(self.paid) * 100 >= i128::from(self.minimum) * i128::from(percent)
        });
        for p in &mut self.plans {
            p.overdue += std::mem::take(&mut p.due);
        }
    }

    /// Goes through the events up to a date, inclusive. They must come in order.
    pub fn advance(&mut self, terms: &CardTerms, rates: &CardRates, events: &[Event], until: Date) {
        for e in events {
            self.check_due(terms, e.date);
            self.accrue(e.date);
            if terms.charges_payment_day && e.nature.is_credit() {
                self.accrue(e.date.tomorrow().unwrap_or(e.date));
            }
            self.apply(terms, rates, e);
        }
        let next = until.tomorrow().unwrap_or(until);
        self.check_due(terms, next);
        self.accrue(next);
        self.plans.retain(|p| p.pending() > 0 || p.deferred > 0 || p.daily > 0);
    }

    fn apply(&mut self, terms: &CardTerms, rates: &CardRates, e: &Event) {
        if e.nature.is_credit() {
            self.paid += e.amount;
            self.credit += e.amount;
            self.use_credit(terms, e.target.as_deref(), e.nature == CardNature::Refund);
            return;
        }
        if e.nature.is_cost() {
            self.booked.push((e.nature, e.amount));
        }
        let own = match e.nature {
            CardNature::Advance if !rates.advance.is_empty() => &rates.advance,
            _ => &rates.purchase,
        };
        let installments = if e.nature.is_cost() { 1 } else { e.installments.max(1) };
        self.plans.push(Plan {
            id: e.id.clone(),
            date: e.date,
            nature: e.nature,
            amount: e.amount,
            installments,
            billed: 0,
            quota: terms.installment(e.amount, installments),
            unbilled: e.amount,
            due: 0,
            overdue: 0,
            with_interest: e.with_interest,
            rate: e.rate.or_else(|| in_force(own, e.date)),
            deferred: 0,
            daily: 0,
        });
        self.use_credit(terms, None, false);
    }

    /// Applies the available credit: overdue, then the minimum, then what was not due yet.
    fn use_credit(&mut self, terms: &CardTerms, target: Option<&str>, refund: bool) {
        let mut left = std::mem::take(&mut self.credit);
        if left == 0 {
            return;
        }
        // The refund of a purchase lowers that purchase before anything else.
        if refund && let Some(id) = target {
            self.pay_plan(id, &mut left);
        }
        let mut order: Vec<usize> = (0..self.plans.len()).collect();
        order.sort_by_key(|i| (!self.plans[*i].nature.is_cost(), self.plans[*i].date));
        for i in &order {
            Plan::pay(&mut left, &mut self.plans[*i].overdue);
        }
        for i in &order {
            Plan::pay(&mut left, &mut self.plans[*i].due);
        }
        if !refund && let Some(id) = target {
            self.pay_plan(id, &mut left);
        }
        order.sort_by_key(|i| {
            let p = &self.plans[*i];
            let term = i64::from(p.installments_left());
            let rank = match terms.excess {
                ExcessPolicy::OldestPurchase => 0,
                // An untargeted refund lowers what is about to be billed.
                ExcessPolicy::LastInstallments if refund => term,
                ExcessPolicy::LastInstallments => -term,
            };
            (!p.nature.is_cost(), rank, p.date)
        });
        for i in &order {
            Plan::pay(&mut left, &mut self.plans[*i].unbilled);
        }
        self.credit = left;
    }

    fn pay_plan(&mut self, id: &str, left: &mut i64) {
        for p in self.plans.iter_mut().filter(|p| p.id == id) {
            Plan::pay(left, &mut p.unbilled);
            Plan::pay(left, &mut p.due);
            Plan::pay(left, &mut p.overdue);
        }
    }

    /// Closes the period: bills the installments and adds interest and fees.
    pub fn close(&mut self, terms: &CardTerms, rates: &CardRates, cutoff: Date) -> Bill {
        let mut missing = vec![];
        let mut b = Breakdown {
            previous: self.plans.iter().map(Plan::billed_pending).sum(),
            ..Breakdown::default()
        };
        let mut plans = vec![];
        let mut interest = 0;
        for p in &mut self.plans {
            let own = p.interest_at_cutoff(terms, &mut missing);
            interest += own;
            if p.unbilled == 0 && own != 0 {
                plans.push(p.billed_as(0, own));
            }
            if p.unbilled == 0 {
                continue;
            }
            let left = p.installments_left();
            if terms.excess == ExcessPolicy::OldestPurchase {
                p.quota = terms.installment(p.unbilled, left);
            }
            let capital = if left <= 1 { p.unbilled } else { p.quota.min(p.unbilled) };
            p.unbilled -= capital;
            p.due += capital;
            p.billed += 1;
            let item = match p.nature {
                CardNature::Advance => &mut b.advances,
                CardNature::Fee => &mut b.fees,
                CardNature::Interest => &mut b.interest,
                CardNature::LateInterest => &mut b.late_interest,
                _ if p.installments > 1 => &mut b.installments,
                _ => &mut b.single,
            };
            *item += capital;
            if !p.nature.is_cost() {
                plans.push(p.billed_as(capital, own));
            }
        }
        interest += self.rolled_interest(terms, rates, cutoff, &mut missing);
        let late = match in_force(&rates.late, cutoff) {
            _ if self.late_daily == 0 => 0,
            Some(rate) => round(terms, rate.late_days_of(self.late_daily)),
            None => {
                missing.push(MissingRate::Late);
                0
            }
        };
        let booked = |nature| self.booked.iter().any(|(n, _)| *n == nature);
        let interest = if booked(CardNature::Interest) { 0 } else { interest };
        let late = if booked(CardNature::LateInterest) { 0 } else { late };
        let has_fee = self.booked.contains(&(CardNature::Fee, terms.monthly_fee));
        let fee = if has_fee { 0 } else { terms.monthly_fee };
        b.interest += interest;
        b.late_interest += late;
        b.fees += fee;
        for (nature, amount) in [
            (CardNature::Interest, interest),
            (CardNature::LateInterest, late),
            (CardNature::Fee, fee),
        ] {
            if amount > 0 {
                self.plans.push(Plan::billed_cost(nature, cutoff, amount));
            }
        }
        let from = self.last_cutoff.and_then(|d| d.tomorrow().ok());
        let charged = self.minimum_pending();
        self.use_credit(terms, None, false);
        b.credit = charged - self.minimum_pending();
        missing.sort_unstable();
        missing.dedup();
        let bill = Bill {
            from,
            cutoff,
            due: terms.due_date(cutoff),
            minimum: self.minimum_pending(),
            total: self.debt(),
            breakdown: b,
            plans,
            unrecorded_interest: interest,
            unrecorded_late: late,
            unrecorded_fee: fee,
            missing_rates: missing,
        };
        self.start_period(cutoff, bill.due, bill.minimum);
        bill
    }

    fn rolled_interest(
        &self,
        terms: &CardTerms,
        rates: &CardRates,
        cutoff: Date,
        missing: &mut Vec<MissingRate>,
    ) -> i64 {
        if self.rolled_daily == 0 {
            return 0;
        }
        if let Some(rate) = in_force(&rates.purchase, cutoff) {
            return round(terms, terms.interest(rate, self.rolled_daily));
        }
        missing.push(MissingRate::Purchase);
        0
    }

    fn start_period(&mut self, cutoff: Date, due: Date, minimum: i64) {
        self.until = Some(cutoff);
        self.last_cutoff = Some(cutoff);
        self.due_date = Some(due);
        self.minimum = minimum;
        self.paid = 0;
        (self.rolled_daily, self.late_daily) = (0, 0);
        self.booked.clear();
        self.plans.retain(|p| p.pending() > 0 || p.deferred > 0);
    }

    /// Replaces the calculated values of the cutoff just closed with those of the statement.
    pub fn correct(&mut self, terms: &CardTerms, real: &RealBill) {
        if !real.plans.is_empty() {
            // Interest waiting for the next cutoff is not printed in the statement.
            let mut plans = real.plans.clone();
            for p in &mut plans {
                p.deferred =
                    self.plans.iter().find(|x| x.id == p.id).map_or(p.deferred, |own| own.deferred);
            }
            self.plans = plans;
            self.credit = 0;
        }
        let known: i64 = self.minimum_pending();
        self.settle(terms, real.minimum.max(0) - known, real, true);
        let unbilled: i64 = self.plans.iter().map(|p| p.unbilled).sum();
        self.settle(terms, (real.total - real.minimum).max(0) - unbilled, real, false);
        self.credit = (-real.total).max(0);
        self.start_period(real.cutoff, real.due, real.minimum);
    }

    /// Adds or removes a debt so that the minimum, or what comes after it, matches.
    fn settle(&mut self, terms: &CardTerms, difference: i64, real: &RealBill, billed: bool) {
        if difference > 0 {
            self.add_difference(terms, difference, real, billed);
            return;
        }
        let mut extra = -difference;
        for p in self.plans.iter_mut().rev() {
            if billed {
                Plan::pay(&mut extra, &mut p.due);
                Plan::pay(&mut extra, &mut p.overdue);
            } else {
                Plan::pay(&mut extra, &mut p.unbilled);
            }
        }
    }

    fn add_difference(&mut self, terms: &CardTerms, mut left: i64, real: &RealBill, billed: bool) {
        // Without detail, the calculated interest is already among the plans.
        if billed && !real.plans.is_empty() {
            left = self.add_charges(real, left);
        }
        if left == 0 {
            return;
        }
        let mut plan = Plan::billed_cost(CardNature::Purchase, real.cutoff, left);
        plan.id = "difference".into();
        if !billed {
            (plan.unbilled, plan.due, plan.installments) = (left, 0, 2);
            plan.quota = terms.installment(left, 1);
        }
        self.plans.push(plan);
    }

    fn add_charges(&mut self, real: &RealBill, mut left: i64) -> i64 {
        for (nature, amount) in
            [(CardNature::Interest, real.interest), (CardNature::LateInterest, real.late_interest)]
        {
            let amount = amount.clamp(0, left);
            if amount > 0 {
                self.plans.push(Plan::billed_cost(nature, real.cutoff, amount));
                left -= amount;
            }
        }
        left
    }
}

/// Monthly interest goes to the peso; daily interest, to the cent.
fn round(terms: &CardTerms, amount: i64) -> i64 {
    match terms.interest_method {
        InterestMethod::Daily => amount,
        InterestMethod::Monthly => cents(divide_rounding(amount.into(), 100) * 100),
    }
}

impl Plan {
    fn billed_cost(nature: CardNature, date: Date, amount: i64) -> Self {
        Self {
            id: nature.code().into(),
            date,
            nature,
            amount,
            installments: 1,
            billed: 1,
            quota: amount,
            unbilled: 0,
            due: amount,
            overdue: 0,
            with_interest: false,
            rate: None,
            deferred: 0,
            daily: 0,
        }
    }

    /// As a real statement shows it.
    pub fn from_statement(e: &Event, installment: u32, billed: i64, remaining: i64) -> Self {
        Self {
            id: e.id.clone(),
            date: e.date,
            nature: e.nature,
            amount: e.amount,
            installments: e.installments.max(1),
            billed: installment.max(1),
            quota: billed,
            unbilled: remaining,
            due: billed,
            overdue: 0,
            with_interest: e.with_interest,
            rate: e.rate,
            deferred: 0,
            daily: 0,
        }
    }

    fn interest_at_cutoff(&mut self, terms: &CardTerms, missing: &mut Vec<MissingRate>) -> i64 {
        let daily = std::mem::take(&mut self.daily);
        let deferred = std::mem::take(&mut self.deferred);
        if !self.bears_interest() || (daily == 0 && self.unbilled == 0) {
            return deferred;
        }
        let Some(rate) = self.rate else {
            missing.push(MissingRate::Purchase);
            return deferred;
        };
        let own = match terms.interest_method {
            InterestMethod::Monthly => rate.month_of(self.unbilled),
            InterestMethod::Daily => terms.interest(rate, daily),
        };
        let own = round(terms, own);
        if self.billed == 0 && terms.defers_first_interest && self.installments > 1 {
            self.deferred = own;
            return 0;
        }
        own + deferred
    }

    fn billed_as(&self, capital: i64, interest: i64) -> BilledPlan {
        BilledPlan {
            id: self.id.clone(),
            installment: self.billed,
            installments: self.installments,
            capital,
            interest,
            remaining: self.unbilled,
        }
    }
}

/// The cutoff in progress if what is left of the minimum is paid on its due date. `future` holds
/// what is already recorded with a later date.
pub fn next_bill(
    state: &mut State,
    terms: &CardTerms,
    rates: &CardRates,
    today: Date,
    future: &[Event],
) -> Bill {
    let cutoff = state.next_cutoff(terms, today);
    let mut events = future.to_vec();
    let pending = state.minimum_pending();
    if pending > 0 {
        let tomorrow = today.saturating_add(1.day());
        // If the due date has passed, tomorrow.
        let date = state.due_date.map_or(tomorrow, |d| d.max(tomorrow)).min(cutoff);
        events.push(Event::new("projection", date, CardNature::Payment, pending));
        events.sort_by_key(|e| e.date);
    }
    events.retain(|e| e.date <= cutoff);
    state.advance(terms, rates, &events, cutoff);
    state.close(terms, rates, cutoff)
}

/// The cutoffs left if each minimum is paid on its due date and nothing else is bought.
/// Stops once everything is billed.
pub fn project(mut state: State, terms: &CardTerms, rates: &CardRates, most: usize) -> Vec<Bill> {
    // The monthly fee would keep the card open forever.
    let terms = CardTerms { monthly_fee: 0, ..terms.clone() };
    let mut bills = vec![];
    while bills.len() < most && state.plans.iter().any(|p| p.unbilled + p.deferred > 0) {
        let Some(today) = state.until else { break };
        bills.push(next_bill(&mut state, &terms, rates, today, &[]));
    }
    bills
}

/// What a payment would achieve.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "cards/")]
pub struct Simulation {
    /// What was missing to cover the minimum before paying.
    pub minimum_pending: i64,
    /// Part of the minimum left unpaid. It becomes overdue.
    pub shortfall: i64,
    /// Whether the shortfall avoids late interest thanks to the alternative payment.
    pub covers_alternative: bool,
    /// Late interest the next cutoff would charge.
    pub late_interest: i64,
    /// What goes to installments not billed yet, and what is left over.
    pub prepaid: i64,
    pub credit: i64,
    pub debt_after: i64,
    pub next: Option<Bill>,
    /// The next cutoff if exactly the minimum were paid.
    pub next_with_minimum: Option<Bill>,
    /// Interest left until everything is paid, with this payment and with the minimum.
    pub future_interest: i64,
    pub future_interest_with_minimum: i64,
    /// Cutoffs left until nothing is owed.
    pub cutoffs_left: usize,
    pub cutoffs_left_with_minimum: usize,
    pub missing_rates: Vec<MissingRate>,
}

/// Far more than any installment plan lasts.
const HORIZON: usize = 120;

/// `state` is that of today. `payment` can go to a chosen purchase once the minimum is covered.
pub fn simulate(
    state: &State,
    terms: &CardTerms,
    rates: &CardRates,
    payment: &Event,
) -> Simulation {
    let close_next = |events: &[Event]| {
        let mut s = state.clone();
        let cutoff = s.next_cutoff(terms, payment.date);
        s.advance(terms, rates, events, cutoff);
        let bill = s.close(terms, rates, cutoff);
        let rest = project(s, terms, rates, HORIZON);
        (bill, rest)
    };
    let minimum_pending = state.minimum_pending();
    let mut paid = state.clone();
    paid.advance(terms, rates, std::slice::from_ref(payment), payment.date);
    let shortfall = paid.minimum_pending();
    let on_time = state.due_date.is_some_and(|d| payment.date <= d);
    let covers_alternative = shortfall > 0
        && on_time
        && terms.alternative_percent.is_some_and(|percent| {
            i128::from(paid.paid) * 100 >= i128::from(state.minimum) * i128::from(percent)
        });
    let (next, rest) = close_next(std::slice::from_ref(payment));
    let minimum = Event { amount: minimum_pending, target: None, ..payment.clone() };
    let (base_next, base_rest) =
        close_next(if minimum_pending > 0 { std::slice::from_ref(&minimum) } else { &[] });
    let interest = |first: &Bill, rest: &[Bill]| {
        std::iter::once(first)
            .chain(rest)
            .map(|b| b.breakdown.interest + b.breakdown.late_interest)
            .sum()
    };
    let count = |first: &Bill, rest: &[Bill]| usize::from(first.total > 0) + rest.len();
    let mut missing_rates = next.missing_rates.clone();
    missing_rates.extend(rest.iter().flat_map(|b| &b.missing_rates));
    missing_rates.sort_unstable();
    missing_rates.dedup();
    let covered = minimum_pending - shortfall;
    Simulation {
        minimum_pending,
        shortfall,
        covers_alternative,
        late_interest: next.breakdown.late_interest,
        prepaid: (payment.amount - covered - (paid.credit - state.credit)).max(0),
        credit: paid.credit,
        debt_after: paid.debt(),
        future_interest: interest(&next, &rest),
        future_interest_with_minimum: interest(&base_next, &base_rest),
        cutoffs_left: count(&next, &rest),
        cutoffs_left_with_minimum: count(&base_next, &base_rest),
        next: Some(next),
        next_with_minimum: Some(base_next),
        missing_rates,
    }
}

#[cfg(test)]
mod tests;

pub mod book;
