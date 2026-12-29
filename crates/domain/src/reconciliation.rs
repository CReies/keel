//! Which transactions may explain the difference between the bank and Keel.

use crate::money::rate::Rate;
use jiff::{Unit, civil::Date};
use serde::Serialize;
use ts_rs::TS;

/// A transaction seen from the account being reconciled.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Record {
    pub id: String,
    pub date: Date,
    /// Signed the way it affects the account.
    pub amount: i64,
    pub verified: bool,
    pub has_gmf: bool,
    /// Normalized description.
    pub text: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, TS)]
#[serde(rename_all = "snake_case")]
#[ts(export, export_to = "accounts/")]
pub enum ExplanationReason {
    /// Two identical records a few days apart.
    Duplicate,
    /// Recorded in Keel, not yet confirmed by the bank.
    Pending,
    /// Entered as income when it was an expense, or the other way around.
    InvertedSign,
    /// Dated after the cutoff, but the bank already counts it.
    AfterCutoff,
    /// The bank charged the tax on transactions and it is not recorded.
    MissingGmf,
    /// An identical one appears in the previous month and is missing from this one.
    MissingRecurring,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export, export_to = "accounts/")]
pub struct Explanation {
    pub reason: ExplanationReason,
    /// The transactions pointed at. In a duplicate, the last one is the extra.
    pub ids: Vec<String>,
    /// How much of the difference they account for.
    pub amount: i64,
    pub explains_all: bool,
}

const MAX_RESULTS: usize = 8;

/// `difference` is what the bank says minus what Keel says, as of the cutoff date.
/// `tax` is the one charged on what leaves the account, if there is one.
pub fn explain(
    difference: i64,
    cutoff: Date,
    records: &[Record],
    tax: Option<Rate>,
) -> Vec<Explanation> {
    if difference == 0 {
        return vec![];
    }
    let (to, after): (Vec<_>, Vec<_>) =
        records.iter().filter(|r| r.amount != 0).partition(|r| r.date <= cutoff);
    let mut all = duplicates(&to);
    all.extend(pending(difference, &to));
    all.extend(
        to.iter().map(|r| one(ExplanationReason::InvertedSign, r, r.amount.saturating_mul(-2))),
    );
    all.extend(after.iter().map(|r| one(ExplanationReason::AfterCutoff, r, r.amount)));
    all.extend(tax.map(|tax| without_tax(&to, tax)).unwrap_or_default());
    all.extend(recurring(difference, cutoff, &to));
    for e in &mut all {
        e.explains_all = e.amount == difference;
    }
    // A duplicate deserves a look even if it explains only part. Anything else would be noise.
    all.retain(|e| e.explains_all || e.reason == ExplanationReason::Duplicate);
    all.sort_by_key(|e| !e.explains_all);
    all.into_iter().take(MAX_RESULTS).collect()
}

fn one(reason: ExplanationReason, r: &Record, amount: i64) -> Explanation {
    Explanation { reason, ids: vec![r.id.clone()], amount, explains_all: false }
}

pub fn days(from: Date, to: Date) -> i32 {
    from.until((Unit::Day, to)).map_or(i32::MAX, |s| s.get_days())
}

fn duplicates(records: &[&Record]) -> Vec<Explanation> {
    let mut order = records.to_vec();
    order.sort_by(|a, b| (a.amount, a.date, &a.id).cmp(&(b.amount, b.date, &b.id)));
    let mut pairs: Vec<_> = order
        .windows(2)
        .filter(|p| {
            let (a, b) = (p[0], p[1]);
            let similar = a.text.contains(&b.text) || b.text.contains(&a.text);
            // If the bank confirmed both, they are two.
            let both_confirmed = a.verified && b.verified;
            a.amount == b.amount && similar && days(a.date, b.date) <= 3 && !both_confirmed
        })
        .collect();
    pairs.sort_by_key(|p| std::cmp::Reverse(p[1].date));
    pairs
        .into_iter()
        .map(|p| {
            // The extra one is the one the bank has not confirmed.
            let (kept, extra) = if p[1].verified { (p[1], p[0]) } else { (p[0], p[1]) };
            Explanation {
                reason: ExplanationReason::Duplicate,
                ids: vec![kept.id.clone(), extra.id.clone()],
                amount: -extra.amount,
                explains_all: false,
            }
        })
        .collect()
}

/// A single one, a pair, or all the pending ones together.
fn pending(difference: i64, records: &[&Record]) -> Vec<Explanation> {
    let mut p: Vec<_> = records.iter().filter(|r| !r.verified).copied().collect();
    p.sort_by_key(|r| std::cmp::Reverse(r.date));
    let several = |list: &[&Record]| Explanation {
        reason: ExplanationReason::Pending,
        ids: list.iter().map(|r| r.id.clone()).collect(),
        amount: list.iter().map(|r| -r.amount).sum(),
        explains_all: false,
    };
    let singles: Vec<_> =
        p.iter().filter(|r| -r.amount == difference).map(|r| several(&[r])).collect();
    if !singles.is_empty() {
        return singles;
    }
    let nearby = &p[..p.len().min(60)];
    for (i, a) in nearby.iter().enumerate() {
        if let Some(b) = nearby[i + 1..].iter().find(|b| -(a.amount + b.amount) == difference) {
            return vec![several(&[a, b])];
        }
    }
    if p.len() > 2 { vec![several(&p)] } else { vec![] }
}

fn without_tax(records: &[&Record], tax: Rate) -> Vec<Explanation> {
    records
        .iter()
        .filter(|r| r.amount < 0 && !r.has_gmf)
        .map(|r| one(ExplanationReason::MissingGmf, r, -tax.share_of(-r.amount)))
        .collect()
}

/// An identical charge a month earlier, without its match in the last twenty days.
fn recurring(difference: i64, cutoff: Date, records: &[&Record]) -> Vec<Explanation> {
    let equal: Vec<_> = records.iter().filter(|r| r.amount == difference).collect();
    if equal.iter().any(|r| days(r.date, cutoff) <= 20) {
        return vec![];
    }
    equal
        .into_iter()
        .filter(|r| days(r.date, cutoff) <= 40)
        .map(|r| one(ExplanationReason::MissingRecurring, r, r.amount))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::civil::date;

    fn r(id: &str, day: i8, amount: i64, text: &str) -> Record {
        Record {
            id: id.into(),
            date: date(2027, 3, day),
            amount,
            verified: false,
            has_gmf: false,
            text: text.into(),
        }
    }

    fn reasons(difference: i64, records: &[Record]) -> Vec<(ExplanationReason, Vec<String>)> {
        explain(difference, date(2027, 3, 15), records, Rate::parse("0.4"))
            .into_iter()
            .filter(|e| e.explains_all)
            .map(|e| (e.reason, e.ids))
            .collect()
    }

    fn confirmed(mut r: Record) -> Record {
        r.verified = true;
        r
    }

    #[test]
    fn without_a_difference_there_is_nothing_to_explain() {
        assert!(reasons(0, &[r("a", 1, -100, ""), r("b", 1, -100, "")]).is_empty());
    }

    #[test]
    fn points_at_the_unconfirmed_duplicate_as_the_extra() {
        let list = [r("a", 3, -50_00, "taxi"), confirmed(r("b", 4, -50_00, "taxi"))];
        assert_eq!(
            reasons(50_00, &list)[0],
            (ExplanationReason::Duplicate, vec!["b".into(), "a".into()])
        );
    }

    #[test]
    fn two_identical_confirmed_purchases_are_not_duplicates() {
        let list = [confirmed(r("a", 3, -50_00, "taxi")), confirmed(r("b", 3, -50_00, "taxi"))];
        assert!(!reasons(50_00, &list).iter().any(|e| e.0 == ExplanationReason::Duplicate));
        let list = [r("a", 3, -50_00, "taxi"), r("b", 9, -50_00, "taxi")];
        assert!(!reasons(50_00, &list).iter().any(|e| e.0 == ExplanationReason::Duplicate));
    }

    #[test]
    fn finds_one_two_or_all_pending() {
        let list = [r("a", 3, -10, "x"), r("b", 5, -25, "y"), r("c", 8, -40, "z")];
        let ids = |d| reasons(d, &list).into_iter().find(|e| e.0 == ExplanationReason::Pending);
        assert_eq!(ids(25).unwrap().1, ["b"]);
        assert_eq!(ids(35).unwrap().1, ["b", "a"]);
        assert_eq!(ids(75).unwrap().1.len(), 3);
        assert_eq!(ids(33), None);
    }

    #[test]
    fn detects_a_flipped_sign_and_a_later_date() {
        let list = [confirmed(r("a", 3, 30_00, "")), r("b", 17, -12_00, "")];
        assert_eq!(reasons(-60_00, &list), [(ExplanationReason::InvertedSign, vec!["a".into()])]);
        assert_eq!(reasons(-12_00, &list), [(ExplanationReason::AfterCutoff, vec!["b".into()])]);
    }

    #[test]
    fn detects_the_gmf_charged_by_the_bank() {
        let mut list = [confirmed(r("a", 3, -1_000_000_00, ""))];
        assert_eq!(reasons(-4_000_00, &list), [(ExplanationReason::MissingGmf, vec!["a".into()])]);
        assert!(explain(-4_000_00, date(2027, 3, 15), &list, None).is_empty());
        list[0].has_gmf = true;
        assert!(reasons(-4_000_00, &list).is_empty());
    }

    #[test]
    fn remembers_a_recurring_charge_that_is_missing() {
        let mut before = confirmed(r("a", 1, -33_900_00, "music"));
        before.date = date(2027, 2, 12);
        assert_eq!(
            reasons(-33_900_00, std::slice::from_ref(&before)),
            [(ExplanationReason::MissingRecurring, vec!["a".into()])]
        );
        let already = confirmed(r("b", 12, -33_900_00, "music"));
        assert!(reasons(-33_900_00, &[before, already]).is_empty());
    }
}
