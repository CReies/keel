//! What repeats over time: on which dates it falls, how much it costs and what is still open.
//!
//! Dates always come from the first one, never from the previous one. That way the 31st goes
//! back to the 31st after February.

use crate::money::divide_rounding;
use jiff::{Span, civil::Date};
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "schedules/")]
pub enum FrequencyUnit {
    Once,
    Day,
    Week,
    /// Twice a month, fifteen days apart: the 15th and the 30th, or the 5th and the 20th.
    HalfMonth,
    Month,
    Year,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct Recurrence {
    #[ts(type = "string")]
    pub start: Date,
    pub unit: FrequencyUnit,
    /// Every how many units. One if it happens once or twice a month.
    pub every: u32,
    /// The last day of the month, even if `start` falls on a shorter one. Twice a month, it is
    /// the 15th and the last day.
    pub month_end: bool,
    /// The last day it can fall on.
    #[ts(type = "string | null")]
    pub until: Option<Date>,
}

const LAST_YEAR: i16 = 2100;

impl Recurrence {
    pub fn is_valid(&self) -> bool {
        use FrequencyUnit::{Day, HalfMonth, Month, Once, Week, Year};
        let every = match self.unit {
            Once | HalfMonth => self.every == 1,
            Day | Week | Month | Year => (1..=366).contains(&self.every),
        };
        let is_last = self.start == self.start.last_of_month();
        let month_end = !self.month_end
            || match self.unit {
                Month | Year => is_last,
                HalfMonth => is_last || self.start.day() == 15,
                Once | Day | Week => false,
            };
        every && month_end && self.until.is_none_or(|u| u >= self.start)
    }

    /// Whether both fall on the same dates, leaving aside when they end.
    pub fn same_dates(&self, other: &Self) -> bool {
        Self { until: None, ..self.clone() } == Self { until: None, ..other.clone() }
    }

    fn date(&self, n: u32) -> Option<Date> {
        let steps = i64::from(n) * i64::from(self.every);
        let day = self.start.day();
        let date = match self.unit {
            FrequencyUnit::Once => (n == 0).then_some(self.start),
            FrequencyUnit::Day => self.after_days(steps),
            FrequencyUnit::Week => self.after_days(steps * 7),
            FrequencyUnit::Month => self.in_month(steps, if self.month_end { 31 } else { day }),
            FrequencyUnit::Year => self.in_month(steps * 12, if self.month_end { 31 } else { day }),
            FrequencyUnit::HalfMonth => {
                let starts_late = day > 15;
                let (early, late) = match (self.month_end, starts_late) {
                    (true, _) => (15, 31),
                    (false, true) => ((day - 15).min(15), day),
                    (false, false) => (day, day + 15),
                };
                let half = steps + i64::from(starts_late);
                self.in_month(half / 2, if half % 2 == 0 { early } else { late })
            }
        }?;
        (date.year() <= LAST_YEAR && self.until.is_none_or(|u| date <= u)).then_some(date)
    }

    fn after_days(&self, days: i64) -> Option<Date> {
        self.start.checked_add(Span::new().try_days(days).ok()?).ok()
    }

    /// That day, `months` after the month of the start, or the last one if it does not reach it.
    fn in_month(&self, months: i64, day: i8) -> Option<Date> {
        let month = self.start.first_of_month();
        let month = month.checked_add(Span::new().try_months(months).ok()?).ok()?;
        Date::new(month.year(), month.month(), day.min(month.days_in_month())).ok()
    }

    /// Every date, in order.
    pub fn dates(&self) -> impl Iterator<Item = Date> + '_ {
        (0..).map_while(|n| self.date(n))
    }

    /// What it adds up to in a year. Nothing if it does not repeat.
    pub fn yearly(&self, amount: i64) -> i64 {
        let every = i128::from(self.every.max(1));
        let (times, over) = match self.unit {
            FrequencyUnit::Once => (0, 1),
            FrequencyUnit::Day => (365, every),
            FrequencyUnit::Week => (365, 7 * every),
            FrequencyUnit::HalfMonth => (24, 1),
            FrequencyUnit::Month => (12, every),
            FrequencyUnit::Year => (1, every),
        };
        let total = divide_rounding(i128::from(amount) * times, over);
        i64::try_from(total).unwrap_or(i64::MAX)
    }
}

/// How much it costs from a date on.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct Price {
    #[ts(type = "string")]
    pub from: Date,
    pub amount: i64,
}

/// The price on a date. Before the first one, the first one applies. They come in order.
pub fn price_on(prices: &[Price], date: Date) -> Option<i64> {
    prices.iter().rev().find(|p| p.from <= date).or(prices.first()).map(|p| p.amount)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "schedules/")]
pub struct PriceIncrease {
    #[ts(type = "string")]
    pub from: Date,
    pub previous: i64,
    pub amount: i64,
}

/// The last change of price, if it went up from `since` on.
pub fn increase(prices: &[Price], since: Date) -> Option<PriceIncrease> {
    let [.., before, last] = prices else { return None };
    (last.amount > before.amount && last.from >= since).then_some(PriceIncrease {
        from: last.from,
        previous: before.amount,
        amount: last.amount,
    })
}

/// The dates that nobody has resolved yet, by recording or skipping them.
#[derive(Debug, Clone, Copy)]
pub struct Agenda<'a> {
    pub recurrence: &'a Recurrence,
    pub resolved: &'a BTreeSet<Date>,
    /// Paused or cancelled: nothing falls from this day on.
    pub stopped_from: Option<Date>,
}

impl<'a> Agenda<'a> {
    pub fn open(self) -> impl Iterator<Item = Date> + 'a {
        self.recurrence
            .dates()
            .take_while(move |d| self.stopped_from.is_none_or(|s| *d < s))
            .filter(move |d| !self.resolved.contains(d))
    }

    /// Those that already arrived.
    pub fn pending(self, today: Date) -> Vec<Date> {
        self.open().take_while(|d| *d <= today).collect()
    }

    /// The first one still to come.
    pub fn next(self, today: Date) -> Option<Date> {
        self.open().find(|d| *d > today)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use FrequencyUnit::{Day, HalfMonth, Month, Once, Week, Year};
    use jiff::civil::date;

    fn every(n: u32, unit: FrequencyUnit, start: Date) -> Recurrence {
        Recurrence { start, unit, every: n, month_end: false, until: None }
    }

    fn at_month_end(unit: FrequencyUnit, start: Date) -> Recurrence {
        Recurrence { month_end: true, ..every(1, unit, start) }
    }

    fn first(r: &Recurrence, n: usize) -> Vec<String> {
        r.dates().take(n).map(|d| d.to_string()).collect()
    }

    #[test]
    fn day_31_returns_after_shorter_months() {
        assert_eq!(
            first(&every(1, Month, date(2026, 12, 31)), 6),
            ["2026-12-31", "2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30", "2027-05-31"]
        );
    }

    #[test]
    fn day_30_and_29_only_shrink_in_february() {
        assert_eq!(
            first(&every(1, Month, date(2027, 1, 30)), 3),
            ["2027-01-30", "2027-02-28", "2027-03-30"]
        );
        assert_eq!(
            first(&every(1, Month, date(2028, 1, 29)), 3),
            ["2028-01-29", "2028-02-29", "2028-03-29"]
        );
    }

    #[test]
    fn from_a_short_month_the_last_day_is_chosen_or_not() {
        let start = date(2027, 2, 28);
        assert_eq!(first(&every(1, Month, start), 2), ["2027-02-28", "2027-03-28"]);
        assert_eq!(
            first(&at_month_end(Month, start), 4),
            ["2027-02-28", "2027-03-31", "2027-04-30", "2027-05-31"]
        );
    }

    #[test]
    fn a_leap_day_repeats_every_year() {
        assert_eq!(
            first(&every(1, Year, date(2028, 2, 29)), 5),
            ["2028-02-29", "2029-02-28", "2030-02-28", "2031-02-28", "2032-02-29"]
        );
        assert_eq!(first(&at_month_end(Year, date(2027, 2, 28)), 2), ["2027-02-28", "2028-02-29"]);
    }

    #[test]
    fn crosses_the_year() {
        assert_eq!(
            first(&every(3, Month, date(2026, 11, 30)), 3),
            ["2026-11-30", "2027-02-28", "2027-05-30"]
        );
        assert_eq!(
            first(&every(2, Week, date(2026, 12, 24)), 3),
            ["2026-12-24", "2027-01-07", "2027-01-21"]
        );
        assert_eq!(
            first(&every(30, Day, date(2028, 1, 31)), 3),
            ["2028-01-31", "2028-03-01", "2028-03-31"]
        );
    }

    #[test]
    fn twice_a_month() {
        assert_eq!(
            first(&every(1, HalfMonth, date(2027, 1, 15)), 6),
            ["2027-01-15", "2027-01-30", "2027-02-15", "2027-02-28", "2027-03-15", "2027-03-30"]
        );
        assert_eq!(
            first(&every(1, HalfMonth, date(2026, 12, 20)), 4),
            ["2026-12-20", "2027-01-05", "2027-01-20", "2027-02-05"]
        );
        assert_eq!(
            first(&at_month_end(HalfMonth, date(2027, 2, 28)), 4),
            ["2027-02-28", "2027-03-15", "2027-03-31", "2027-04-15"]
        );
        assert_eq!(
            first(&at_month_end(HalfMonth, date(2027, 1, 15)), 2),
            ["2027-01-15", "2027-01-31"]
        );
        assert_eq!(
            first(&every(1, HalfMonth, date(2027, 1, 31)), 3),
            ["2027-01-31", "2027-02-15", "2027-02-28"]
        );
    }

    #[test]
    fn any_start_is_its_own_first_date_and_never_repeats_one() {
        for unit in [Day, Week, HalfMonth, Month, Year] {
            for n in 0..366 {
                let start = date(2028, 1, 1).saturating_add(Span::new().days(n));
                let dates: Vec<Date> = every(1, unit, start).dates().take(30).collect();
                assert_eq!(dates[0], start);
                assert!(dates.windows(2).all(|d| d[0] < d[1]), "{unit:?} from {start}");
            }
        }
    }

    #[test]
    fn it_ends() {
        let day = date(2027, 1, 10);
        assert_eq!(first(&every(1, Once, day), 5), ["2027-01-10"]);
        let until = Recurrence { until: Some(date(2027, 3, 10)), ..every(1, Month, day) };
        assert_eq!(first(&until, 9), ["2027-01-10", "2027-02-10", "2027-03-10"]);
        assert!(every(1, Year, day).dates().last().unwrap() <= date(2100, 12, 31));
    }

    #[test]
    fn rejects_what_makes_no_sense() {
        let day = date(2027, 1, 10);
        assert!(every(1, Month, day).is_valid());
        assert!(!every(0, Month, day).is_valid());
        assert!(!every(2, Once, day).is_valid());
        assert!(!every(2, HalfMonth, day).is_valid());
        assert!(!at_month_end(Month, day).is_valid());
        assert!(!at_month_end(Week, date(2027, 1, 31)).is_valid());
        assert!(at_month_end(HalfMonth, date(2027, 1, 15)).is_valid());
        assert!(!Recurrence { until: Some(date(2027, 1, 9)), ..every(1, Month, day) }.is_valid());
    }

    #[test]
    fn yearly_cost() {
        let day = date(2027, 1, 10);
        assert_eq!(every(1, Month, day).yearly(38_900_00), 466_800_00);
        assert_eq!(every(3, Month, day).yearly(100_000_00), 400_000_00);
        assert_eq!(every(2, Year, day).yearly(100_000_01), 50_000_01);
        assert_eq!(every(1, HalfMonth, day).yearly(1_000_00), 24_000_00);
        assert_eq!(every(1, Week, day).yearly(7_000_00), 365_000_00);
        assert_eq!(every(1, Once, day).yearly(7_000_00), 0);
        assert_eq!(every(1, Day, day).yearly(i64::MAX), i64::MAX);
    }

    #[test]
    fn each_date_keeps_its_price() {
        let p = |from, amount| Price { from, amount };
        let prices = [p(date(2027, 1, 5), 100), p(date(2027, 3, 5), 130)];
        assert_eq!(price_on(&prices, date(2026, 12, 5)), Some(100));
        assert_eq!(price_on(&prices, date(2027, 3, 4)), Some(100));
        assert_eq!(price_on(&prices, date(2027, 3, 5)), Some(130));
        assert_eq!(price_on(&[], date(2027, 3, 5)), None);

        let up = increase(&prices, date(2027, 2, 10)).unwrap();
        assert_eq!((up.previous, up.amount), (100, 130));
        assert_eq!(increase(&prices, date(2027, 3, 6)), None, "it is no longer news");
        assert_eq!(increase(&prices[..1], date(2027, 1, 1)), None);
        let down = [prices[1], p(date(2027, 4, 5), 90)];
        assert_eq!(increase(&down, date(2027, 1, 1)), None);
    }

    #[test]
    fn what_is_open_does_not_depend_on_the_order() {
        let r = every(1, Month, date(2027, 1, 31));
        let resolved = BTreeSet::from([date(2027, 2, 28)]);
        let agenda = Agenda { recurrence: &r, resolved: &resolved, stopped_from: None };
        let today = date(2027, 3, 31);
        assert_eq!(agenda.pending(today), [date(2027, 1, 31), date(2027, 3, 31)]);
        assert_eq!(agenda.next(today), Some(date(2027, 4, 30)));

        let stopped = Agenda { stopped_from: Some(date(2027, 3, 31)), ..agenda };
        assert_eq!(stopped.pending(today), [date(2027, 1, 31)], "what was owed is still owed");
        assert_eq!(stopped.next(today), None);
    }
}
