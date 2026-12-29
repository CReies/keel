//! Certificates of deposit: a capital that earns a fixed rate until a day.

use crate::money::rate::Rate;
use crate::money::{MAX_AMOUNT, divide_rounding};
use jiff::{ToSpan, civil::Date};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use ts_rs::TS;

/// How the bank counts the days of the year.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub enum DayCount {
    /// Months of thirty days.
    #[serde(rename = "360")]
    Commercial,
    /// The days of the calendar.
    #[serde(rename = "365")]
    Calendar,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "investments/")]
pub enum Payout {
    Maturity,
    Monthly,
    Quarterly,
    Semiannual,
    Annual,
}

impl Payout {
    fn months(self) -> Option<i32> {
        match self {
            Self::Maturity => None,
            Self::Monthly => Some(1),
            Self::Quarterly => Some(3),
            Self::Semiannual => Some(6),
            Self::Annual => Some(12),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct CdtTerms {
    pub principal: i64,
    pub annual: Rate,
    #[ts(type = "string")]
    pub opened: Date,
    #[ts(type = "string")]
    pub maturity: Date,
    pub day_count: DayCount,
    pub payout: Payout,
    /// Percent of the interest the bank keeps for the tax office.
    pub withholding: Rate,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct Interest {
    pub gross: i64,
    pub withheld: i64,
    pub net: i64,
}

impl Interest {
    fn plus(self, other: Self) -> Self {
        Self {
            gross: self.gross.saturating_add(other.gross),
            withheld: self.withheld.saturating_add(other.withheld),
            net: self.net.saturating_add(other.net),
        }
    }
}

/// Interest paid on a day. The last one falls on the maturity.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "investments/")]
pub struct InterestPayment {
    #[ts(type = "string")]
    pub date: Date,
    pub interest: Interest,
}

const MAX_YEARS: i16 = 20;

impl CdtTerms {
    pub fn is_valid(&self) -> bool {
        let hundred = Rate::parse("100").unwrap_or(self.annual);
        (1..=MAX_AMOUNT / 100).contains(&self.principal)
            && self.maturity > self.opened
            && self.maturity <= self.opened.saturating_add(MAX_YEARS.years())
            && self.annual <= hundred
            && self.withholding <= hundred
    }

    /// Days since the opening, as the bank counts them.
    fn days(&self, date: Date) -> u32 {
        let date = date.clamp(self.opened, self.maturity);
        let elapsed = |from: Date| u32::try_from((date - from).get_days()).unwrap_or(0);
        if self.day_count == DayCount::Calendar {
            return elapsed(self.opened);
        }
        // Whole months count thirty, also the ones that end on a shorter day: Jan 31 to Feb 28.
        let between = (i32::from(date.year()) - i32::from(self.opened.year())) * 12
            + i32::from(date.month())
            - i32::from(self.opened.month());
        let whole = if self.after(between) > date { between - 1 } else { between };
        u32::try_from(whole).unwrap_or(0) * 30 + elapsed(self.after(whole)).min(30)
    }

    /// Always from the opening day: a 31 goes through February 28 and back to 31.
    fn after(&self, months: i32) -> Date {
        self.opened.saturating_add(months.months())
    }

    fn interest(&self, from: Date, to: Date) -> Interest {
        self.interest_of(self.days(to).saturating_sub(self.days(from)))
    }

    fn interest_of(&self, days: u32) -> Interest {
        let base = if self.day_count == DayCount::Commercial { 360 } else { 365 };
        let gross = self.annual.growth_of(self.principal, days, base);
        let withheld = self.withholding.share_of(gross);
        Interest { gross, withheld, net: gross - withheld }
    }

    /// Every payment, in order. The last one is always on the maturity.
    pub fn payments(&self) -> Vec<InterestPayment> {
        let mut dates = vec![];
        if let Some(step) = self.payout.months() {
            let regular = (1..).map(|n| self.after(n * step));
            dates.extend(regular.take_while(|d| *d < self.maturity));
        }
        dates.push(self.maturity);
        let mut from = self.opened;
        // The periods share a few lengths, and each one costs a root with many digits.
        let mut known: HashMap<u32, Interest> = HashMap::new();
        dates
            .into_iter()
            .map(|date| {
                let days = self.days(date).saturating_sub(self.days(from));
                let interest = *known.entry(days).or_insert_with(|| self.interest_of(days));
                from = date;
                InterestPayment { date, interest }
            })
            .collect()
    }

    /// Everything it pays until the maturity.
    pub fn total(&self) -> Interest {
        self.payments().iter().fold(Interest::default(), |a, p| a.plus(p.interest))
    }

    /// What it has earned up to a day and is still owed: the payments that are not in `paid` and
    /// the days of the current period. After the maturity it earns nothing more.
    pub fn owed(&self, date: Date, paid: &[Date]) -> Interest {
        let mut from = self.opened;
        let mut owed = Interest::default();
        for p in self.payments() {
            if p.date > date {
                return owed.plus(self.interest(from, date.max(from)));
            }
            if !paid.contains(&p.date) {
                owed = owed.plus(p.interest);
            }
            from = p.date;
        }
        owed
    }
}

impl Rate {
    /// Interest of a capital after some days of a year of `base`, compounding.
    fn growth_of(self, capital: i64, days: u32, base: u32) -> i64 {
        let (factor, one) = self.factor(days, base);
        i64::try_from(divide_rounding(i128::from(capital) * (factor - one), one))
            .unwrap_or(MAX_AMOUNT)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    fn cdt(payout: Payout, day_count: DayCount, opened: Date, maturity: Date) -> CdtTerms {
        CdtTerms {
            principal: 10_000_000_00,
            annual: Rate::parse("10").unwrap(),
            opened,
            maturity,
            day_count,
            payout,
            withholding: Rate::parse("4").unwrap(),
        }
    }

    #[test]
    fn a_whole_year_earns_exactly_the_annual_rate() {
        for base in [DayCount::Commercial, DayCount::Calendar] {
            let c = cdt(Payout::Maturity, base, date(2026, 3, 10), date(2027, 3, 10));
            assert_eq!(
                c.total(),
                Interest { gross: 1_000_000_00, withheld: 40_000_00, net: 960_000_00 }
            );
        }
        let two = cdt(Payout::Maturity, DayCount::Commercial, date(2026, 3, 10), date(2028, 3, 10));
        assert_eq!(two.total().gross, 2_100_000_00);
    }

    #[test]
    fn a_short_term_compounds_its_days() {
        // 10,000,000 × (1.1^(90/365) − 1) and × (1.1^(90/360) − 1).
        let c = cdt(Payout::Maturity, DayCount::Calendar, date(2027, 1, 1), date(2027, 4, 1));
        assert_eq!(c.total().gross, 237_794_68);
        let c = cdt(Payout::Maturity, DayCount::Commercial, date(2027, 1, 1), date(2027, 4, 1));
        assert_eq!(c.total().gross, 241_136_89);
    }

    #[test]
    fn monthly_payments_keep_the_day_and_are_equal() {
        let c = cdt(Payout::Monthly, DayCount::Commercial, date(2027, 12, 31), date(2028, 4, 30));
        let p = c.payments();
        assert_eq!(
            p.iter().map(|p| p.date).collect::<Vec<_>>(),
            [date(2028, 1, 31), date(2028, 2, 29), date(2028, 3, 31), date(2028, 4, 30)]
        );
        // 1.1^(1/12) − 1 = 0.797414 % a month, also in February.
        assert!(p.iter().all(|p| p.interest.gross == 79_741_40), "{p:?}");
    }

    #[test]
    fn the_last_period_may_be_shorter() {
        let c = cdt(Payout::Quarterly, DayCount::Calendar, date(2027, 1, 15), date(2027, 5, 15));
        let p = c.payments();
        assert_eq!(p.len(), 2);
        assert_eq!(p[1].date, date(2027, 5, 15));
        assert!(p[1].interest.gross < p[0].interest.gross);
    }

    #[test]
    fn owes_what_was_earned_and_not_paid() {
        let c = cdt(Payout::Monthly, DayCount::Commercial, date(2027, 1, 10), date(2027, 4, 10));
        let monthly = c.payments()[0].interest.net;
        assert_eq!(c.owed(date(2027, 1, 10), &[]).net, 0);
        assert_eq!(c.owed(date(2020, 1, 1), &[]).net, 0);
        assert_eq!(c.owed(date(2027, 2, 10), &[]).net, monthly);
        assert_eq!(c.owed(date(2027, 2, 10), &[date(2027, 2, 10)]).net, 0);
        let halfway = c.owed(date(2027, 2, 25), &[date(2027, 2, 10)]).net;
        assert!(halfway > monthly * 49 / 100 && halfway < monthly / 2, "{halfway} of {monthly}");
        // It stops at the maturity.
        assert_eq!(c.owed(date(2027, 4, 10), &[]), c.total());
        assert_eq!(c.owed(date(2030, 1, 1), &[]), c.total());
    }

    #[test]
    fn it_never_goes_down_from_one_day_to_the_next() {
        for base in [DayCount::Commercial, DayCount::Calendar] {
            let c = cdt(Payout::Maturity, base, date(2027, 12, 31), date(2029, 3, 1));
            let mut before = 0;
            let mut day = c.opened;
            while day <= c.maturity {
                let owed = c.owed(day, &[]).net;
                assert!(owed >= before, "{day}");
                before = owed;
                day = day.tomorrow().unwrap();
            }
        }
    }

    #[test]
    fn rejects_impossible_terms() {
        let good = cdt(Payout::Maturity, DayCount::Calendar, date(2027, 1, 1), date(2027, 4, 1));
        assert!(good.is_valid());
        let rate = |t| Rate::parse(t).unwrap();
        assert!(!CdtTerms { principal: 0, ..good.clone() }.is_valid());
        assert!(!CdtTerms { maturity: good.opened, ..good.clone() }.is_valid());
        assert!(!CdtTerms { maturity: date(2048, 1, 1), ..good.clone() }.is_valid());
        assert!(!CdtTerms { annual: rate("101"), ..good.clone() }.is_valid());
        assert!(!CdtTerms { withholding: rate("101"), ..good }.is_valid());
    }

    #[test]
    fn the_largest_terms_do_not_overflow() {
        let c = CdtTerms {
            principal: MAX_AMOUNT / 100,
            annual: Rate::parse("100").unwrap(),
            opened: date(2027, 1, 1),
            maturity: date(2047, 1, 1),
            day_count: DayCount::Calendar,
            payout: Payout::Maturity,
            withholding: Rate::parse("0").unwrap(),
        };
        assert!(c.is_valid() && c.total().gross > 0);
    }
}
