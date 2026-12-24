use super::*;
use jiff::civil::date;

fn rate(text: &str) -> Rate {
    Rate::parse(text).unwrap()
}

fn history(text: &str) -> Vec<DatedRate> {
    vec![DatedRate { from: date(2027, 1, 1), annual: rate(text) }]
}

fn rates(purchase: &str) -> CardRates {
    CardRates { purchase: history(purchase), ..CardRates::default() }
}

/// Cuts off on the 15th and is paid on the 5th.
fn terms() -> CardTerms {
    CardTerms::new(15, PaymentRule::DayOfMonth(5))
}

fn buy(id: &str, day: Date, amount: i64, installments: u32, with_interest: bool) -> Event {
    Event { installments, with_interest, ..Event::new(id, day, CardNature::Purchase, amount) }
}

fn pay(day: Date, amount: i64) -> Event {
    Event::new("payment", day, CardNature::Payment, amount)
}

/// Goes through every cutoff up to the last one and returns them all.
fn bills(t: &CardTerms, r: &CardRates, events: &[Event], cutoffs: &[Date]) -> (Vec<Bill>, State) {
    let mut s = State::default();
    let mut from = Date::MIN;
    let list = cutoffs
        .iter()
        .map(|c| {
            let period: Vec<Event> =
                events.iter().filter(|e| e.date >= from && e.date <= *c).cloned().collect();
            from = c.tomorrow().unwrap();
            s.advance(t, r, &period, *c);
            s.close(t, r, *c)
        })
        .collect();
    (list, s)
}

const FEB: Date = Date::constant(2027, 2, 15);
const MAR: Date = Date::constant(2027, 3, 15);
const APR: Date = Date::constant(2027, 4, 15);

fn reference(with_interest: bool) -> Vec<Event> {
    vec![
        buy("a", date(2027, 2, 3), 600_000_00, 2, with_interest),
        // Pays the first installment, with its interest, on time.
        pay(date(2027, 3, 1), if with_interest { 311_262_00 } else { 300_000_00 }),
        buy("b", date(2027, 3, 2), 850_000_00, 1, false),
        buy("c", date(2027, 3, 9), 1_200_000_00, 3, false),
    ]
}

#[test]
fn the_reference_example_is_exact() {
    let (b, _) = bills(&terms(), &CardRates::default(), &reference(false), &[FEB, MAR]);
    assert_eq!((b[1].minimum, b[1].total), (1_550_000_00, 2_350_000_00));
    assert_eq!(
        b[1].breakdown,
        Breakdown { single: 850_000_00, installments: 700_000_00, ..Breakdown::default() }
    );
    assert_eq!((b[1].due, b[1].from), (date(2027, 4, 5), Some(date(2027, 2, 16))));
    assert!(b[1].missing_rates.is_empty());
}

#[test]
fn the_reference_example_with_interest_is_exact() {
    let (b, _) = bills(&terms(), &rates("25"), &reference(true), &[FEB, MAR]);
    // The first installment charges a whole month on the 600,000.
    assert_eq!(b[0].minimum, 311_262_00);
    assert_eq!(b[1].breakdown.previous, 0);
    assert_eq!(b[1].breakdown.interest, 5_631_00);
    assert_eq!((b[1].minimum, b[1].total), (1_555_631_00, 2_355_631_00));
}

#[test]
fn asks_for_the_rate_it_needs() {
    let (b, _) = bills(&terms(), &CardRates::default(), &reference(true), &[FEB, MAR]);
    assert_eq!(b[0].missing_rates, [MissingRate::Purchase]);
    assert_eq!(b[0].breakdown.interest, 0);
    // One installment never bears interest, even if marked.
    let single = [buy("a", date(2027, 2, 3), 100_00, 1, true)];
    let (b, _) = bills(&terms(), &CardRates::default(), &single, &[FEB]);
    assert!(b[0].missing_rates.is_empty());
}

#[test]
fn the_last_installment_takes_the_remainder() {
    let e = [buy("a", date(2027, 2, 3), 100_00, 3, false)];
    let cutoffs = [FEB, MAR, APR, date(2027, 5, 15)];
    let paid: Vec<Event> = e
        .iter()
        .cloned()
        .chain([pay(date(2027, 3, 1), 33_33), pay(date(2027, 4, 1), 33_33)])
        .chain([pay(date(2027, 5, 1), 33_34)])
        .collect();
    let (b, s) = bills(&terms(), &CardRates::default(), &paid, &cutoffs);
    assert_eq!(b.iter().map(|b| b.minimum).collect::<Vec<_>>(), [33_33, 33_33, 33_34, 0]);
    assert_eq!((s.debt(), s.plans.len()), (0, 0));
    // 200.00 in three: rounding or dropping the fraction.
    assert_eq!(terms().installment(200_00, 3), 66_67);
    let truncates = CardTerms { truncates_installments: true, ..terms() };
    assert_eq!(truncates.installment(200_00, 3), 66_66);
}

#[test]
fn a_purchase_on_the_cutoff_day_enters_that_cutoff() {
    let e = [buy("a", FEB, 10_00, 1, false), buy("b", date(2027, 2, 16), 7_00, 1, false)];
    let (b, _) = bills(&terms(), &CardRates::default(), &e, &[FEB]);
    assert_eq!(b[0].total, 10_00);
    let excludes = CardTerms { includes_cutoff_day: false, ..terms() };
    assert_eq!(excludes.cutoff_from(date(2027, 2, 1)), date(2027, 2, 14));
    assert_eq!(excludes.cutoff_from(FEB), date(2027, 3, 14));
}

#[test]
fn calendar_of_short_months_and_moved_cutoffs() {
    let t = CardTerms::new(31, PaymentRule::DayOfMonth(31));
    assert_eq!(t.cutoff_from(date(2027, 2, 1)), date(2027, 2, 28));
    assert_eq!(t.cutoff_from(date(2028, 2, 1)), date(2028, 2, 29));
    assert_eq!(t.cutoff_after(date(2027, 1, 31)), date(2027, 2, 28));
    assert_eq!(t.cutoff_after(date(2027, 2, 28)), date(2027, 3, 31));
    assert_eq!(t.due_date(date(2027, 1, 31)), date(2027, 2, 28));
    // The bank cut off two days early: the next one is a month away, not two days.
    let t = CardTerms::new(30, PaymentRule::DayOfMonth(10));
    assert_eq!(t.cutoff_after(date(2027, 8, 28)), date(2027, 9, 30));
    assert_eq!(t.due_date(date(2027, 12, 30)), date(2028, 1, 10));
    // Cutoff and payment in the same month, or some days later.
    let t = CardTerms::new(5, PaymentRule::DayOfMonth(20));
    assert_eq!(t.due_date(date(2027, 8, 5)), date(2027, 8, 20));
    let t = CardTerms::new(25, PaymentRule::DaysAfter(18));
    assert_eq!(t.due_date(date(2027, 12, 25)), date(2028, 1, 12));
    let first = CardTerms { includes_cutoff_day: false, ..CardTerms::new(1, t.payment) };
    assert_eq!(first.cutoff_from(date(2027, 3, 1)), date(2027, 3, 31));
}

#[test]
fn rejects_terms_out_of_range() {
    assert!(terms().is_valid());
    for t in [
        CardTerms { cutoff_day: 0, ..terms() },
        CardTerms { cutoff_day: 32, ..terms() },
        CardTerms { payment: PaymentRule::DaysAfter(0), ..terms() },
        CardTerms { payment: PaymentRule::DayOfMonth(40), ..terms() },
        CardTerms { monthly_fee: -1, ..terms() },
        CardTerms { alternative_percent: Some(0), ..terms() },
    ] {
        assert!(!t.is_valid());
    }
}

#[test]
fn the_monthly_fee_is_charged_once() {
    let t = CardTerms { monthly_fee: 30_000_00, ..terms() };
    let e = [buy("a", date(2027, 2, 3), 50_000_00, 1, false)];
    let (b, _) = bills(&t, &CardRates::default(), &e, &[FEB]);
    assert_eq!((b[0].minimum, b[0].unrecorded_fee), (80_000_00, 30_000_00));
    // Already recorded: it is not added again. Another fee does not replace it.
    let fee = |amount| Event::new("f", date(2027, 2, 9), CardNature::Fee, amount);
    let (b, _) = bills(&t, &CardRates::default(), &[fee(30_000_00)], &[FEB]);
    assert_eq!((b[0].minimum, b[0].unrecorded_fee), (30_000_00, 0));
    let (b, _) = bills(&t, &CardRates::default(), &[fee(2_000_00)], &[FEB]);
    assert_eq!((b[0].breakdown.fees, b[0].minimum), (32_000_00, 32_000_00));
}

#[test]
fn paying_less_leaves_the_rest_overdue_with_late_interest() {
    let e = [buy("a", date(2027, 2, 3), 500_000_00, 1, false), pay(date(2027, 3, 1), 200_000_00)];
    let mut r = CardRates::default();
    let (b, _) = bills(&terms(), &r, &e, &[FEB, MAR]);
    assert_eq!(b[1].missing_rates, [MissingRate::Late]);
    assert_eq!((b[1].breakdown.previous, b[1].minimum), (300_000_00, 300_000_00));
    r.late = history("28");
    let (b, _) = bills(&terms(), &r, &e, &[FEB, MAR]);
    // Ten days: March 6 to 15.
    let late = round(&terms(), rate("28").late_days_of(300_000_00 * 10));
    assert!(late > 0);
    assert_eq!((b[1].breakdown.late_interest, b[1].minimum), (late, 300_000_00 + late));
    // Paying on the due date is on time.
    let e = [e[0].clone(), pay(date(2027, 3, 5), 500_000_00)];
    let (b, _) = bills(&terms(), &r, &e, &[FEB, MAR]);
    assert_eq!((b[1].minimum, b[1].total), (0, 0));
    // A day late charges one day.
    let e = [e[0].clone(), pay(date(2027, 3, 7), 500_000_00)];
    let (b, _) = bills(&terms(), &r, &e, &[FEB, MAR]);
    assert_eq!(b[1].breakdown.late_interest, round(&terms(), rate("28").late_days_of(500_000_00)));
}

#[test]
fn the_alternative_payment_avoids_late_interest() {
    let t = CardTerms { alternative_percent: Some(30), ..terms() };
    let mut r = rates("25");
    r.late = history("28");
    let e = |paid| [buy("a", date(2027, 2, 3), 500_000_00, 1, false), pay(date(2027, 3, 1), paid)];
    let (b, _) = bills(&t, &r, &e(150_000_00), &[FEB, MAR]);
    assert_eq!(b[1].breakdown.late_interest, 0);
    assert!(b[1].breakdown.interest > 0);
    let (b, _) = bills(&t, &r, &e(149_999_99), &[FEB, MAR]);
    assert!(b[1].breakdown.late_interest > 0);
    assert_eq!(b[1].breakdown.interest, 0);
}

#[test]
fn the_excess_shortens_the_term_or_goes_to_the_chosen_purchase() {
    let first = [
        buy("a", date(2027, 2, 3), 600_000_00, 6, false),
        buy("b", date(2027, 2, 4), 300_000_00, 3, false),
    ];
    let run = |t: &CardTerms, target: Option<&str>| {
        let extra =
            Event { target: target.map(str::to_owned), ..pay(date(2027, 3, 1), 350_000_00) };
        let mut e = first.to_vec();
        e.push(extra);
        let (b, s) = bills(t, &CardRates::default(), &e, &[FEB, MAR]);
        let left = |id: &str| s.plans.iter().find(|p| p.id == id).map_or(0, |p| p.unbilled);
        (b[1].minimum, left("a"), left("b"))
    };
    // Minimum of 200,000 and 150,000 of excess: it comes out of the farthest installments of "a".
    assert_eq!(run(&terms(), None), (200_000_00, 250_000_00, 100_000_00));
    assert_eq!(run(&terms(), Some("b")), (150_000_00, 400_000_00, 0));
    // Oldest first, with lower installments: 350,000 left in five.
    let oldest = CardTerms { excess: ExcessPolicy::OldestPurchase, ..terms() };
    assert_eq!(run(&oldest, None), (170_000_00, 280_000_00, 100_000_00));
}

#[test]
fn costs_are_paid_before_purchases() {
    let t = CardTerms { excess: ExcessPolicy::OldestPurchase, ..terms() };
    let e = [
        buy("a", date(2027, 2, 3), 100_000_00, 1, false),
        Event::new("f", date(2027, 2, 6), CardNature::Fee, 4_000_00),
        pay(date(2027, 2, 6), 50_000_00),
    ];
    let (b, _) = bills(&t, &CardRates::default(), &e, &[FEB]);
    assert_eq!((b[0].breakdown.fees, b[0].breakdown.single), (0, 54_000_00));
}

#[test]
fn a_refund_lowers_its_purchase_or_the_bill() {
    let e = |target: Option<&str>| {
        [
            buy("a", date(2027, 2, 3), 600_000_00, 6, false),
            buy("b", date(2027, 2, 4), 80_000_00, 1, false),
            Event {
                target: target.map(str::to_owned),
                ..Event::new("r", date(2027, 2, 9), CardNature::Refund, 30_000_00)
            },
        ]
    };
    let (b, _) = bills(&terms(), &CardRates::default(), &e(None), &[FEB]);
    assert_eq!((b[0].minimum, b[0].total), (150_000_00, 650_000_00));
    let (b, _) = bills(&terms(), &CardRates::default(), &e(Some("a")), &[FEB]);
    assert_eq!((b[0].minimum, b[0].total), (180_000_00, 650_000_00));
}

#[test]
fn a_balance_in_favor_waits_for_the_next_purchase() {
    let e = [
        buy("a", date(2027, 2, 3), 10_000_00, 1, false),
        pay(date(2027, 2, 9), 25_000_00),
        buy("b", date(2027, 3, 3), 40_000_00, 1, false),
    ];
    let (b, _) = bills(&terms(), &CardRates::default(), &e, &[FEB, MAR]);
    assert_eq!((b[0].minimum, b[0].total), (0, -15_000_00));
    assert_eq!((b[1].minimum, b[1].total), (25_000_00, 25_000_00));
    // It also covers the monthly fee.
    let t = CardTerms { monthly_fee: 5_000_00, ..terms() };
    let (b, _) = bills(&t, &CardRates::default(), &e[..2], &[FEB]);
    assert_eq!((b[0].breakdown.credit, b[0].minimum, b[0].total), (5_000_00, 0, -10_000_00));
}

#[test]
fn an_advance_bears_interest_from_the_first_installment() {
    let advance = Event {
        with_interest: true,
        ..Event::new("a", date(2027, 2, 3), CardNature::Advance, 100_000_00)
    };
    let mut r = rates("20");
    r.advance = history("25");
    let (b, _) = bills(&terms(), &r, std::slice::from_ref(&advance), &[FEB]);
    assert_eq!(b[0].breakdown.advances, 100_000_00);
    assert_eq!(b[0].breakdown.interest, 1_877_00);
}

#[test]
fn daily_interest_counts_the_day_of_the_purchase() {
    let t = CardTerms { interest_method: InterestMethod::Daily, ..terms() };
    let monthly = Rate::from_monthly(rate("1.5"));
    let mut e = buy("a", date(2027, 2, 12), 200_000_00, 10, true);
    e.rate = Some(monthly);
    let (b, _) = bills(&t, &CardRates::default(), std::slice::from_ref(&e), &[FEB]);
    // February 12 to 15 are four days.
    assert_eq!((b[0].breakdown.interest, b[0].breakdown.installments), (400_00, 20_000_00));

    // Deferred, it is charged in the second cutoff, and a payment lowers the balance from its day.
    let t = CardTerms { defers_first_interest: true, ..t };
    let e = [e, pay(date(2027, 3, 1), 20_000_00)];
    let (b, _) = bills(&t, &CardRates::default(), &e, &[FEB, MAR]);
    assert_eq!(b[0].breakdown.interest, 0);
    // 4 days + 13 days on 200,000 and 15 days on 180,000.
    assert_eq!(b[1].breakdown.interest, 1_700_00 + 1_350_00);
    // Where the day of the payment still counts, it is one more day on what was paid.
    let t = CardTerms { charges_payment_day: true, ..t };
    let (b, _) = bills(&t, &CardRates::default(), &e, &[FEB, MAR]);
    assert_eq!(b[1].breakdown.interest, 3_050_00 + 10_00);
}

#[test]
fn recorded_interest_replaces_the_calculated_one() {
    let mut e = reference(true);
    e.push(Event::new("i", MAR, CardNature::Interest, 5_600_00));
    let (b, _) = bills(&terms(), &rates("25"), &e, &[FEB, MAR]);
    assert_eq!((b[1].breakdown.interest, b[1].unrecorded_interest), (5_600_00, 0));
    assert_eq!(b[1].minimum, 1_555_600_00);
}

#[test]
fn the_real_statement_rules_from_then_on() {
    let t = terms();
    let r = CardRates::default();
    let mut s = State::default();
    s.advance(&t, &r, &[buy("a", date(2027, 2, 3), 600_000_00, 6, false)], FEB);
    s.close(&t, &r, FEB);
    let mut real = RealBill {
        cutoff: FEB,
        due: date(2027, 3, 8),
        minimum: 112_000_00,
        total: 620_000_00,
        interest: 0,
        late_interest: 0,
        plans: vec![],
    };
    let mut manual = s.clone();
    manual.correct(&t, &real);
    assert_eq!((manual.minimum_pending(), manual.debt()), (112_000_00, 620_000_00));
    assert_eq!(manual.due_date, Some(date(2027, 3, 8)));

    // With its detail, each purchase continues where the bank says.
    let e = buy("a", date(2027, 2, 3), 600_000_00, 4, false);
    real.plans = vec![Plan::from_statement(&e, 1, 150_000_00, 450_000_00)];
    (real.minimum, real.total, real.interest) = (152_000_00, 602_000_00, 2_000_00);
    s.correct(&t, &real);
    assert_eq!((s.minimum_pending(), s.debt()), (152_000_00, 602_000_00));
    s.advance(&t, &r, &[pay(date(2027, 3, 8), 152_000_00)], MAR);
    let b = s.close(&t, &r, MAR);
    assert_eq!((b.minimum, b.total), (150_000_00, 450_000_00));
    assert_eq!((b.plans[0].installment, b.plans[0].installments), (2, 4));

    // A lower or negative total also rules.
    (real.minimum, real.total, real.plans) = (0, -9_000_00, vec![]);
    s.correct(&t, &real);
    assert_eq!((s.minimum_pending(), s.debt()), (0, -9_000_00));
}

#[test]
fn projects_the_cutoffs_left() {
    let e = [buy("a", date(2027, 2, 3), 600_000_00, 6, true)];
    let (b, s) = bills(&terms(), &rates("25"), &e, &[FEB]);
    let next = project(s, &terms(), &rates("25"), 120);
    assert_eq!(next.len(), 5);
    assert_eq!(next[0].cutoff, MAR);
    assert_eq!(next[0].breakdown.interest, round(&terms(), rate("25").month_of(500_000_00)));
    assert!(next.windows(2).all(|p| p[0].minimum > p[1].minimum));
    assert_eq!(next[4].total, 100_000_00 + next[4].breakdown.interest);
    assert!(b[0].total > 600_000_00);
}

#[test]
fn simulates_paying_less_exactly_and_more() {
    let e = [buy("a", date(2027, 2, 3), 600_000_00, 6, true)];
    let mut r = rates("25");
    r.late = history("28");
    let (b, mut s) = bills(&terms(), &r, &e, &[FEB]);
    s.advance(&terms(), &r, &[], date(2027, 2, 20));
    let minimum = b[0].minimum;
    let run = |amount| simulate(&s, &terms(), &r, &pay(date(2027, 3, 1), amount));

    let exact = run(minimum);
    assert_eq!((exact.shortfall, exact.late_interest, exact.prepaid), (0, 0, 0));
    assert_eq!(exact.next, exact.next_with_minimum);
    assert_eq!(exact.cutoffs_left, 5);

    let less = run(minimum - 50_000_00);
    assert_eq!(less.shortfall, 50_000_00);
    assert!(less.late_interest > 0 && !less.covers_alternative);
    assert_eq!(less.next.unwrap().breakdown.previous, 50_000_00);

    let more = run(minimum + 200_000_00);
    assert_eq!((more.prepaid, more.cutoffs_left), (200_000_00, 3));
    assert!(more.future_interest < more.future_interest_with_minimum);

    let all = run(b[0].total + 1_000_00);
    assert_eq!((all.credit, all.debt_after, all.cutoffs_left), (1_000_00, -1_000_00, 0));
    assert_eq!(all.prepaid, 500_000_00);
}

#[test]
fn debts_always_add_up() {
    // Purchases minus payments, plus what the cutoffs added, is what is owed.
    let t =
        CardTerms { excess: ExcessPolicy::OldestPurchase, truncates_installments: true, ..terms() };
    let r = rates("25");
    let mut s = State::default();
    let (mut from, mut owed, mut seed) = (date(2027, 1, 16), 0, 7_i64);
    for month in 0..40 {
        let cutoff = t.cutoff_from(from);
        let mut events = vec![];
        for i in 0..4 {
            seed = (seed * 48_271) % 2_147_483_647;
            let day = from.saturating_add((i * 6).days());
            let amount = seed % 900_000_00 + 1;
            if seed % 3 == 0 {
                events.push(pay(day, amount * 2));
                owed -= amount * 2;
            } else {
                let count = u32::try_from(seed % 12 + 1).unwrap();
                events.push(buy(&format!("{month}-{i}"), day, amount, count, seed % 2 == 0));
                owed += amount;
            }
        }
        s.advance(&t, &r, &events, cutoff);
        let b = s.close(&t, &r, cutoff);
        owed += b.unrecorded_interest + b.unrecorded_late;
        assert_eq!(b.total, owed, "{cutoff}");
        let x = &b.breakdown;
        let items = x.single + x.installments + x.advances + x.interest + x.late_interest + x.fees;
        assert_eq!(b.minimum, items + x.previous - x.credit);
        assert!(s.plans.iter().all(|p| p.unbilled >= 0 && p.due >= 0 && p.overdue >= 0));
        from = cutoff.tomorrow().unwrap();
    }
}
