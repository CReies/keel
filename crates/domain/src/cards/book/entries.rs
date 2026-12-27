use super::*;
/// A real statement as it was saved.
pub struct Saved {
    pub from: Option<Date>,
    pub cutoff: Date,
    pub real: RealStatement,
    /// With the transaction each line stands for. Empty if it was typed by hand.
    pub lines: Vec<(Option<String>, CardLine)>,
}

impl Saved {
    pub(super) fn covers(&self, date: Date) -> bool {
        !self.lines.is_empty() && date <= self.cutoff && self.from.is_none_or(|f| f <= date)
    }

    pub(super) fn plans(&self) -> Vec<Plan> {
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
pub(super) fn line_id(position: usize) -> String {
    format!("line-{position}")
}

/// Every statement repeats a purchase that is still being paid. If the bank dates it far from its
/// transaction only the first one found it, and the next ones follow that one.
pub(super) fn follow_purchases(statements: &mut [Saved]) {
    let mut known: Vec<(Date, i64, String)> = vec![];
    for s in statements {
        let mut used: HashSet<String> = s.lines.iter().filter_map(|(tx, _)| tx.clone()).collect();
        match_purchases(s, &mut known, &mut used);
    }
}

fn match_purchases(
    s: &mut Saved,
    known: &mut Vec<(Date, i64, String)>,
    used: &mut HashSet<String>,
) {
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

pub struct Movement {
    pub id: String,
    pub date: Date,
    pub amount: i64,
    pub kind: Option<TransactionKind>,
    pub description: String,
    pub detail: Option<CardDetail>,
}

impl Movement {
    pub(super) fn event(&self, counted: &HashMap<&str, Date>, statements: &[Saved]) -> Event {
        let tx = &self.id;
        let (date, amount, kind) = (self.date, self.amount, self.kind);
        let detail = self.detail.as_ref();
        let is_credit = amount > 0;
        // A transfer between cards has opposite meanings on its two sides.
        let detail = detail.filter(|d| d.nature.is_credit() == is_credit);

        let nature = detail.as_ref().map_or_else(|| usual_nature(kind, is_credit), |d| d.nature);
        let mut e = Event::new(tx, date, nature, amount.abs());
        match detail {
            Some(d) => {
                e.installments = d.installments;
                e.with_interest = d.with_interest;
                e.rate = d.annual_rate;
                e.target = d.target_id.clone();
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
        e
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

pub(super) fn counted_dates(statements: &[Saved]) -> HashMap<&str, Date> {
    // The day the bank counted each transaction, which may not be its own.
    let mut counted: HashMap<&str, Date> = HashMap::new();
    for s in statements {
        for (tx, l) in s.lines.iter().filter(|(_, l)| l.is_new) {
            if let Some(tx) = tx {
                let from = s.from.unwrap_or(l.row.date).min(s.cutoff);
                let date = l.row.date.clamp(from, s.cutoff);
                counted.entry(tx).or_insert(date);
            }
        }
    }
    counted
}
