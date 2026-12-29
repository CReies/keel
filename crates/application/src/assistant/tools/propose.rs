use super::{Book, Told, date, text};
use crate::accounts::{Account, AccountKind};
use crate::cards::CardDetail;
use crate::categories::CategoryKind;
use crate::transactions::TransactionInput;
use keel_domain::cards::CardNature;
use keel_domain::money::MAX_AMOUNT;
use keel_domain::transactions::TransactionKind;
use serde_json::Value;
use uuid::Uuid;

/// A transaction the model understood, and the number of the proposal it corrects.
pub struct Proposed {
    pub input: TransactionInput,
    pub corrects: Option<i64>,
    /// The numbers of the photos that go with it, if the model said so.
    pub photos: Option<Vec<i64>>,
    /// What the model did not say and was filled in.
    pub no_date: bool,
    pub no_installments: bool,
}

impl Proposed {
    /// A correction only changes what the user corrected: the rest stays as it was.
    pub fn keep(&mut self, was: &TransactionInput) {
        let d = &mut self.input;
        if self.no_date {
            d.date = was.date;
        }
        if d.description.is_empty() {
            d.description.clone_from(&was.description);
        }
        if d.note.is_empty() {
            d.note.clone_from(&was.note);
        }
        d.tags.clone_from(&was.tags);
        if d.kind != was.kind || (d.amount < 0) != (was.amount < 0) {
            return;
        }
        if d.category_id.is_none() {
            d.category_id.clone_from(&was.category_id);
        }
        if (&d.account_id, &d.to_account_id) != (&was.account_id, &was.to_account_id) {
            return;
        }
        d.charges_gmf = was.charges_gmf;
        if d.date == was.date {
            d.to_date = was.to_date;
        }
        if let (Some(k), Some(old)) = (&mut d.card, &was.card)
            && k.nature == old.nature
        {
            if self.no_installments {
                (k.installments, k.with_interest) = (old.installments, old.with_interest);
            }
            k.annual_rate = old.annual_rate;
            k.target_id.clone_from(&old.target_id);
        }
    }
}
/// From "25000" or "12.5" to cents. It never goes through a floating point number.
fn cents(v: &Value) -> Option<i64> {
    let text = match v {
        Value::String(t) => t.trim().to_owned(),
        Value::Number(n) => n.to_string(),
        _ => return None,
    };
    let (whole, fraction) = text.split_once('.').unwrap_or((&text, ""));
    // With three, it is not known whether 25.000 meant thousands: better to ask again.
    let digits = |t: &str| t.bytes().all(|b| b.is_ascii_digit());
    if whole.is_empty()
        || whole.len() > 14
        || fraction.len() > 2
        || !digits(whole)
        || !digits(fraction)
    {
        return None;
    }
    format!("{whole}{fraction:0<2}").parse().ok().filter(|n| (1..=MAX_AMOUNT).contains(n))
}

pub(super) fn propose(book: &Book, a: &Value) -> Told<Proposed> {
    let kind = match text(a, "kind") {
        Some("expense") => TransactionKind::Expense,
        Some("income") => TransactionKind::Income,
        Some("transfer") => TransactionKind::Transfer,
        _ => return Err("kind must be expense, income or transfer.".into()),
    };
    const BAD_AMOUNT: &str =
        "must be a positive number like 25000 or 12.50. If the user did not say it, ask.";
    let amount = cents(&a["amount"]).ok_or(format!("amount {BAD_AMOUNT}"))?;
    let account =
        book.account(text(a, "account").ok_or("Ask the user which account they used.")?)?;
    let is_transfer = kind == TransactionKind::Transfer;
    let refund = kind == TransactionKind::Expense && a["refund"] == true;

    let id = Uuid::now_v7().to_string();
    let date = date(a, "date")?.unwrap_or(book.today);
    if date > book.today {
        return Err(
            "The date has not arrived yet. Only what already happened can be recorded.".into()
        );
    }
    let sign = if refund { -1 } else { 1 };
    let mut d = TransactionInput::new(id, date, kind, account.id.clone(), amount * sign);
    let mut target = None;
    if is_transfer {
        let to =
            book.account(text(a, "to_account").ok_or("Ask the user where the money went.")?)?;
        if to.id == account.id {
            return Err("Both accounts are the same.".into());
        }
        d.to_account_id = Some(to.id.clone());
        if to.currency != account.currency {
            let arrives = cents(&a["to_amount"]);
            d.to_amount =
                Some(arrives.ok_or("They have different currencies: ask how much arrived.")?);
        }
        target = Some(to);
    } else if let Some(name) = text(a, "category") {
        let kind = if refund || kind == TransactionKind::Expense {
            CategoryKind::Expense
        } else {
            CategoryKind::Income
        };
        d.category_id = Some(book.category(name, kind)?.id.clone());
    }
    let cut = |t: &str, n: usize| t.chars().take(n).collect::<String>();
    d.description = text(a, "description").map(|t| cut(t, 200)).unwrap_or_default();
    d.note = text(a, "note").map(|t| cut(t, 1000)).unwrap_or_default();
    let installments = match &a["installments"] {
        Value::Number(n) if account.kind == AccountKind::Card && !refund => {
            let n =
                n.as_u64().and_then(|n| u32::try_from(n).ok()).filter(|n| (1..=120).contains(n));
            n.ok_or("installments goes from 1 to 120.")?
        }
        _ => 1,
    };
    fit_accounts(book, &mut d, account, target, installments, a["with_interest"] != false);
    Ok(Proposed {
        input: d,
        corrects: a["corrects"].as_i64(),
        photos: a["photos"].as_array().map(|l| l.iter().filter_map(Value::as_i64).collect()),
        no_date: a["date"].is_null(),
        no_installments: a["installments"].is_null(),
    })
}

/// What depends on the accounts, with the same defaults as the form.
fn fit_accounts(
    book: &Book,
    d: &mut TransactionInput,
    account: &Account,
    target: Option<&Account>,
    installments: u32,
    interest: bool,
) {
    let refund = d.kind == TransactionKind::Expense && d.amount < 0;
    let leaves = d.kind != TransactionKind::Income && !refund;
    d.charges_gmf = leaves && account.charges_gmf && book.region.tax_on(account.currency).is_some();
    let nature = if target.is_some_and(|t| t.kind == AccountKind::Card) {
        CardNature::Payment
    } else if account.kind != AccountKind::Card {
        d.card = None;
        return;
    } else {
        match d.kind {
            TransactionKind::Transfer => CardNature::Advance,
            TransactionKind::Expense if !refund => CardNature::Purchase,
            _ => CardNature::Refund,
        }
    };
    let deferrable = matches!(nature, CardNature::Purchase | CardNature::Advance);
    let installments = if deferrable { installments } else { 1 };
    let costs = installments > 1 || nature == CardNature::Advance;
    let with_interest = deferrable && costs && interest;
    d.card = Some(CardDetail {
        nature,
        installments,
        with_interest,
        annual_rate: None,
        target_id: None,
    });
}

/// After choosing other accounts, outside the form of the web.
pub fn refit(book: &Book, d: &mut TransactionInput) {
    let find = |id: &str| book.accounts.iter().find(|a| a.id == id);
    let Some(account) = find(&d.account_id) else { return };
    let target = d.to_account_id.as_deref().and_then(find);
    let (n, interest) = d
        .card
        .as_ref()
        .map_or((1, true), |k| (k.installments, k.with_interest || k.installments == 1));
    fit_accounts(book, d, account, target, n, interest);
}

#[cfg(test)]
#[allow(clippy::inconsistent_digit_grouping)]
mod tests {
    use super::super::money;
    use super::*;
    use keel_domain::money::Currency;
    use serde_json::json;

    #[test]
    fn reads_amounts_exactly_or_not_at_all() {
        for (text, wanted) in [("25000", 25_000_00), ("12.5", 12_50), ("0.01", 1), ("7.00", 7_00)] {
            assert_eq!(cents(&json!(text)), Some(wanted), "{text}");
        }
        assert_eq!(cents(&json!(25_000)), Some(25_000_00));
        for bad in ["25.000", "1,5", "-3", "0", "", "1e5", "12.345", "999999999999999", "$ 5"] {
            assert_eq!(cents(&json!(bad)), None, "{bad}");
        }
        assert_eq!(cents(&Value::Null), None);
        assert_eq!(money(-1_234_05, Currency::Usd), "USD -1234.05");
    }
}
