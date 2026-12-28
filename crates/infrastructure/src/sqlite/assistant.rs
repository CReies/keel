use super::Sqlite;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::transactions::filter::{Bound, MATCHES};
use jiff::civil::Date;
use keel_application::accounts::AccountKind;
use keel_application::assistant::tools::{Answers, Book, money};
use keel_application::cards::PortfolioReads;
use keel_application::error::AppResult;
use keel_application::summary::{self, SummaryReads};
use keel_application::transactions::{self, TransactionFilter};
use keel_application::{budgets, calendar, cards, goals, loans};
use keel_domain::money::Currency;
use rusqlite::Connection;
use serde_json::{Map, Value, json};
use std::collections::BTreeMap;

impl Answers for Sqlite<'_> {
    fn balances(&self, book: &Book) -> AppResult<Value> {
        balances(self.0, book).map_err(Into::into)
    }
    fn expenses(&self, book: &Book, from: Date, to: Date) -> AppResult<Value> {
        expenses(self.0, book, from, to).map_err(Into::into)
    }
    fn search(&self, book: &Book, f: &TransactionFilter) -> AppResult<Value> {
        search(self.0, book, f).map_err(Into::into)
    }
    fn upcoming(&self, book: &Book, from: Date, to: Date) -> AppResult<Value> {
        upcoming(self.0, book, from, to).map_err(Into::into)
    }
    fn budgets(&self, book: &Book) -> AppResult<Value> {
        budgets(self.0, book).map_err(Into::into)
    }
    fn installments(&self, book: &Book) -> AppResult<Value> {
        installments(self.0, book).map_err(Into::into)
    }
    fn savings(&self, book: &Book) -> AppResult<Value> {
        savings(self.0, book).map_err(Into::into)
    }
}
fn balances(c: &Connection, book: &Book) -> ApiResult<Value> {
    let accounts: Vec<_> = book
        .accounts
        .iter()
        .filter(|a| a.kind != AccountKind::Card)
        .map(|a| json!({ "name": a.name, "kind": a.kind, "worth": money(a.value, a.currency) }))
        .collect();
    let mut totals = BTreeMap::new();
    for a in &book.accounts {
        let t: &mut i64 = totals.entry(a.currency.code()).or_default();
        *t = t.saturating_add(a.value);
    }
    let totals: Map<_, _> = totals
        .into_iter()
        .filter_map(|(code, t)| {
            Some((code.to_owned(), money(t, Currency::from_code(code)?).into()))
        })
        .collect();
    let cards: Vec<_> = cards::all(&Sqlite(c), book.today)?
        .into_iter()
        .map(|k| {
            let mut v = json!({ "name": k.name, "owed": money(k.debt, k.currency) });
            if let Some(s) = k.status {
                v["available"] = money(s.available, k.currency).into();
                v["minimum_pending"] = money(s.minimum_pending, k.currency).into();
                v["due"] = json!(s.due);
                v["overdue"] = s.overdue.into();
            }
            v
        })
        .collect();
    Ok(json!({ "today": book.today, "accounts": accounts, "cards": cards,
        "net_worth_with_cards_and_loans": totals }))
}

fn expenses(c: &Connection, book: &Book, from: Date, to: Date) -> ApiResult<Value> {
    let invalid = || ApiError::Invalid(ErrorCode::InvalidDate);
    let (period, previous) = summary::compare(from, to, book.today, summary::CompareWith::Previous)
        .map_err(|_| invalid())?;
    let currencies: Vec<_> = Sqlite(c).by_currency(&period, &previous)?
        .into_iter()
        .map(|s| {
            let amount = |n| money(n, s.currency);
            // The total of a main category includes its subcategories.
            let mut mains: BTreeMap<String, i64> = BTreeMap::new();
            let mut categories = vec![];
            for k in s.categories.iter().filter(|k| k.total != 0) {
                let path = book.category_path(k.category_id.as_deref());
                let main = path.split(" > ").next().unwrap_or_default().to_owned();
                let t = mains.entry(main).or_default();
                *t = t.saturating_add(k.total);
                categories.push(json!({ "category": path, "expenses": amount(k.total) }));
            }
            let mut mains: Vec<_> = mains.into_iter().collect();
            mains.sort_by_key(|(_, t)| std::cmp::Reverse(*t));
            let mains: Vec<_> = mains
                .into_iter()
                .map(|(name, t)| json!({ "category": name, "expenses": amount(t) }))
                .collect();
            json!({
                "income": amount(s.income), "expenses": amount(s.expenses),
                "difference": amount(s.income.saturating_sub(s.expenses)),
                "previous_period": { "income": amount(s.previous_income), "expenses": amount(s.previous_expenses) },
                "main_categories": mains, "detail": categories
            })
        })
        .collect();
    Ok(json!({ "period": period, "previous_period": previous, "currencies": currencies }))
}

fn search(c: &Connection, book: &Book, f: &TransactionFilter) -> ApiResult<Value> {
    // What each kind added up to, without the tax. A transfer counts what left.
    let mut s = c.prepare_cached(&format!(
        "SELECT m.kind, a.currency, count(DISTINCT m.id),
                sum(CASE WHEN m.kind = 'income' THEN p.amount ELSE -p.amount END)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
         JOIN accounts a ON a.id = p.account_id
         WHERE {MATCHES} AND (m.kind IN ('income','expense') OR (m.kind = 'transfer' AND p.amount < 0))
         GROUP BY 1, 2 ORDER BY 1, 2"
    ))?;
    let rows = s.query_map(Bound::new(f).params().as_slice(), |r| {
        Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, i64>(2)?, r.get(3)?))
    })?;
    let mut totals = vec![];
    for r in rows {
        let (kind, currency, count, total) = r?;
        let currency = Currency::from_code(&currency).unwrap_or(book.region.currency);
        totals.push(json!({ "kind": kind, "count": count, "total": money(total, currency) }));
    }
    let recent: Vec<_> = transactions::list(&Sqlite(c), f)?
        .transactions
        .into_iter()
        .map(|t| {
            let first = t.entries.first();
            let account = first.and_then(|p| book.accounts.iter().find(|a| a.id == p.account_id));
            let currency = account.map_or(book.region.currency, |a| a.currency);
            let installments = t.card.as_ref().map(|k| k.installments).filter(|n| *n > 1);
            json!({
                "date": t.date, "kind": t.kind, "description": t.description, "note": t.note,
                "bought_in_installments": installments,
                "account": account.map(|a| &a.name),
                "category": book.category_path(first.and_then(|p| p.category_id.as_deref())),
                "effect_on_account": money(first.map_or(0, |p| p.amount), currency)
            })
        })
        .collect();
    Ok(json!({ "totals": totals, "most_recent": recent }))
}

fn upcoming(c: &Connection, book: &Book, from: Date, to: Date) -> ApiResult<Value> {
    let v = calendar::build(&Sqlite(c), from, to, book.today)?;
    let item = |i: &calendar::CalendarItem| {
        json!({ "date": i.date, "name": i.name, "flow": i.flow, "status": i.status,
            "amount": money(i.amount, i.currency), "charged_to_a_card": i.on_card, "estimated": i.estimated })
    };
    let totals: Vec<_> = v
        .totals
        .iter()
        .map(|t| json!({ "to_pay": money(t.to_pay, t.currency), "to_receive": money(t.to_receive, t.currency) }))
        .collect();
    Ok(json!({ "overdue": v.overdue.iter().map(item).collect::<Vec<_>>(),
        "items": v.items.iter().map(item).collect::<Vec<_>>(), "totals": totals }))
}

fn budgets(c: &Connection, book: &Book) -> ApiResult<Value> {
    let v = budgets::month(&Sqlite(c), book.today, book.today)?;
    let currencies: Vec<_> = v
        .currencies
        .iter()
        .map(|b| {
            let amount = |n| money(n, b.currency);
            let lines: Vec<_> = b
                .lines
                .iter()
                .map(|l| {
                    json!({ "category": book.category_path(Some(&l.category_id)), "limit": amount(l.limit),
                        "spent": amount(l.spent), "left": amount(l.limit.saturating_sub(l.spent)) })
                })
                .collect();
            json!({ "limit": amount(b.limit), "spent": amount(b.spent), "categories": lines,
                "left": amount(b.limit.saturating_sub(b.spent)) })
        })
        .collect();
    Ok(json!({ "days_left": v.days_left, "currencies": currencies }))
}

fn installments(c: &Connection, book: &Book) -> ApiResult<Value> {
    let mut purchases = vec![];
    for (card, list) in cards::purchases(&Sqlite(c), book.today)? {
        let amount = |n| money(n, card.currency);
        for p in list.iter().filter(|p| p.installments > 1) {
            purchases.push(json!({
                "card": card.name, "purchase": p.description, "date": p.date, "price": amount(p.amount),
                "installments": p.installments, "installments_not_charged_yet": p.installments_left,
                "installment_without_interest": amount(p.installment),
                "interest_in_next_statement": amount(p.interest),
                "charged_and_not_paid_yet": amount(p.billed),
                "still_owed": amount(p.pending), "last_payment_due": p.ends
            }));
        }
    }
    let unknown = book.accounts.iter().filter(|a| a.kind == AccountKind::Card);
    let mut without_terms = vec![];
    for a in unknown {
        if Sqlite(c).card_settings(&a.id)?.is_none() {
            without_terms.push(&a.name);
        }
    }
    let loans: Vec<_> = loans::all(&Sqlite(c), book.today)?
        .into_iter()
        .filter(|l| !l.archived && l.owed > 0)
        .map(|l| {
            json!({
                "name": l.name, "direction": l.direction, "still_owed": money(l.owed, l.currency),
                "installment_with_interest": l.installment.map(|n| money(n, l.currency)),
                "installment_guessed_from_the_payments": l.installment_guessed,
                "installments_left": l.installments_left, "ends": l.due
            })
        })
        .collect();
    Ok(json!({ "card_purchases": purchases, "loans": loans,
        "cards_without_terms_to_calculate_them": without_terms }))
}

fn savings(c: &Connection, book: &Book) -> ApiResult<Value> {
    let list = goals::build(&Sqlite(c), book.today)?;
    let open: Vec<_> = list
        .goals
        .iter()
        .map(|g| {
            let amount = |n| money(n, g.currency);
            let milestones: Vec<_> = g
                .milestones
                .iter()
                .map(|m| json!({ "months": m.months, "amount": amount(m.amount), "reached": m.reached,
                    "missing": amount((m.amount - g.saved).max(0)) }))
                .collect();
            json!({
                "name": g.name, "kind": g.kind, "saved": amount(g.saved), "target": amount(g.target),
                "missing": amount(g.missing), "target_in_months_of_expenses": g.months,
                "deadline": g.deadline, "to_save_each_month": g.monthly.map(amount),
                "lasts_months_of_expenses": g.covers.map(|t| format!("{}.{}", t / 10, t % 10)),
                "milestones": milestones
            })
        })
        .collect();
    let totals: Vec<_> = list
        .totals
        .iter()
        .map(|t| json!({ "saved_for_goals": money(t.assigned, t.currency), "without_a_goal": money(t.free, t.currency) }))
        .collect();
    Ok(json!({ "goals": open, "totals": totals }))
}
