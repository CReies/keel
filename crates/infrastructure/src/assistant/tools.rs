//! What the model may ask of Keel: to look something up or to propose. None of these writes.

use super::provider::{Call, Tool};
use crate::accounts::{self, Account, AccountKind};
use crate::cards::{self, CardDetail};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::transactions::{self, MATCHES, TransactionFilter, TransactionInput};
use crate::{budgets, calendar, goals, loans, summary};
use jiff::{ToSpan, civil::Date};
use keel_application::categories::{Category, CategoryKind, CategoryReads};
use keel_domain::cards::CardNature;
use keel_domain::money::{Currency, MAX_AMOUNT};
use keel_domain::text::normalize;
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, named_params};
use serde_json::{Map, Value, json};
use std::collections::BTreeMap;
use uuid::Uuid;

/// What this person has, to understand what they say. It is read once per turn.
pub struct Book {
    pub today: Date,
    pub accounts: Vec<Account>,
    pub categories: Vec<Category>,
}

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

pub enum Outcome {
    Answer(Value),
    Proposed(Box<Proposed>),
}

/// What goes back to the model when something does not fit. It is not an error of Keel.
type Told<T> = Result<T, String>;

pub fn all() -> Vec<Tool> {
    let text = |d: &str| json!({ "type": "string", "description": d });
    let date = |d: &str| json!({ "type": "string", "description": format!("{d}, YYYY-MM-DD") });
    let object = |properties: Value, required: Value| {
        json!({ "type": "object", "properties": properties, "required": required,
            "additionalProperties": false })
    };
    let range = json!({ "from": date("First day"), "to": date("Last day") });
    vec![
        Tool {
            name: "propose_transaction",
            description: "Shows the user a transaction to confirm. It saves nothing: only the user can \
                          confirm it. Call it once per purchase, income or transfer.",
            parameters: object(
                json!({
                    "kind": { "type": "string", "enum": ["expense", "income", "transfer"] },
                    "amount": text("Always positive, with a point for decimals and no thousands separator: 25000 or 12.50"),
                    "account": text("Exact name of the account or card the money leaves, or enters if it is an income"),
                    "to_account": text("Only for a transfer: exact name of the account or card it goes to"),
                    "to_amount": text("Only for a transfer between currencies: how much arrives"),
                    "category": text("Exact category from the list. Leave it out if none fits or it is a transfer"),
                    "date": date("When it happened. Today if the user does not say"),
                    "description": text("The shop or what was bought, in a few words"),
                    "note": text("Other details worth keeping"),
                    "refund": { "type": "boolean", "description": "Money given back from an earlier expense" },
                    "installments": { "type": "integer", "description": "Only for a card purchase. 1 if not said" },
                    "with_interest": { "type": "boolean", "description": "Only with 2 or more installments. True if not said" },
                    "corrects": { "type": "integer", "description": "Number of the proposal this one corrects, open or already saved" },
                    "photos": { "type": "array", "items": { "type": "integer" },
                        "description": "Numbers of the photos kept with this transaction. Leave it out to keep those of this message; say them only if there are several and not all belong to it, or if it is one of an earlier message" }
                }),
                json!(["kind", "amount", "account"]),
            ),
        },
        Tool {
            name: "get_balances",
            description: "Balance of every account, investment and loan, and what is owed on each card.",
            parameters: object(json!({}), json!([])),
        },
        Tool {
            name: "get_summary",
            description: "Income, expenses and expenses by category between two dates, with the totals.",
            parameters: object(range.clone(), json!(["from", "to"])),
        },
        Tool {
            name: "search_transactions",
            description: "Finds transactions. Gives how many there are, their total and the 20 most recent.",
            parameters: object(
                json!({
                    "text": text("Words of the description or the note"),
                    "account": text("Exact name"),
                    "category": text("Exact category from the list"),
                    "kind": { "type": "string", "enum": ["expense", "income", "transfer"] },
                    "from": date("First day"), "to": date("Last day")
                }),
                json!([]),
            ),
        },
        Tool {
            name: "get_upcoming",
            description: "What has to be paid and received between two dates: cards, subscriptions, loans and CDTs.",
            parameters: object(range, json!(["from", "to"])),
        },
        Tool {
            name: "get_budgets",
            description: "Limit and expenses of this month in each category with a budget.",
            parameters: object(json!({}), json!([])),
        },
        Tool {
            name: "get_installments",
            description: "Everything being paid in installments (cuotas): each purchase on a credit card and each \
                          loan, with the value of the installment, how many are left, what is still owed and \
                          when it ends. Use it for any question about cuotas, purchases still being paid or loans.",
            parameters: object(json!({}), json!([])),
        },
        Tool {
            name: "get_goals",
            description: "Savings goals and the emergency fund: what is saved, what is missing, their milestones \
                          and, for the fund, how many months of expenses it lasts.",
            parameters: object(json!({}), json!([])),
        },
    ]
}

impl Book {
    pub fn read(c: &Connection, today: Date) -> ApiResult<Self> {
        let mut accounts = accounts::all(c, today)?;
        accounts.retain(|a| !a.archived);
        let mut categories = Sqlite(c).categories()?;
        categories.retain(|k| !k.archived);
        Ok(Self { today, accounts, categories })
    }

    /// Those one pays with. Investments and loans have their own screens.
    pub fn payable(&self) -> impl Iterator<Item = &Account> {
        self.accounts
            .iter()
            .filter(|a| !matches!(a.kind, AccountKind::Investment | AccountKind::Loan))
    }

    pub fn account_list(&self) -> String {
        self.payable()
            .map(|a| {
                let kind = match a.kind {
                    AccountKind::Card => "credit card",
                    AccountKind::Cash => "cash",
                    AccountKind::Wallet => "wallet",
                    _ => "bank",
                };
                format!("- {} ({kind}, {})\n", a.name, a.currency.code())
            })
            .collect()
    }

    pub fn category_list(&self, kind: CategoryKind) -> String {
        self.categories
            .iter()
            .filter(|k| k.kind == kind && !k.system)
            .map(|k| format!("- {}\n", self.path(k)))
            .collect()
    }

    pub fn path(&self, k: &Category) -> String {
        match k.parent_id.as_ref().and_then(|id| self.categories.iter().find(|p| p.id == *id)) {
            Some(parent) => format!("{} > {}", parent.name, k.name),
            None => k.name.clone(),
        }
    }

    pub fn category_path(&self, id: Option<&str>) -> String {
        let found = id.and_then(|id| self.categories.iter().find(|k| k.id == id));
        found.map_or_else(|| "Sin categoría".into(), |k| self.path(k))
    }

    pub fn account_name(&self, id: &str) -> &str {
        self.accounts.iter().find(|a| a.id == id).map_or("?", |a| &a.name)
    }

    fn account(&self, name: &str) -> Told<&Account> {
        let wanted = normalize(name.trim());
        self.payable().find(|a| normalize(&a.name) == wanted).ok_or_else(|| {
            let names: Vec<_> = self.payable().map(|a| a.name.as_str()).collect();
            format!(
                "There is no account named that. Accounts: {}. If unsure, ask the user.",
                names.join("; ")
            )
        })
    }

    fn category(&self, name: &str, kind: CategoryKind) -> Told<&Category> {
        let wanted = normalize(name.trim());
        let of_kind = || self.categories.iter().filter(|k| k.kind == kind && !k.system);
        if let Some(exact) = of_kind().find(|k| normalize(&self.path(k)) == wanted) {
            return Ok(exact);
        }
        let mut same = of_kind().filter(|k| normalize(&k.name) == wanted);
        match (same.next(), same.next()) {
            (Some(one), None) => Ok(one),
            _ => Err(
                "That category is not in the list. Use one exactly as written, or leave it out."
                    .into(),
            ),
        }
    }
}

/// Runs a tool. What it answers is only data of this person.
pub fn run(c: &Connection, book: &Book, call: &Call) -> ApiResult<Told<Outcome>> {
    let a = &call.arguments;
    let told = match call.name.as_str() {
        "propose_transaction" => {
            return Ok(propose(book, a).map(|p| Outcome::Proposed(Box::new(p))));
        }
        "get_balances" => Ok(balances(c, book)?),
        "get_summary" => match range(a) {
            Ok((from, to)) => Ok(expenses(c, book, from, to)?),
            Err(e) => Err(e),
        },
        "search_transactions" => match filter(book, a) {
            Ok(f) => Ok(search(c, book, &f)?),
            Err(e) => Err(e),
        },
        "get_upcoming" => match range(a) {
            Ok((from, to)) if to <= from.saturating_add(400.days()) => {
                Ok(upcoming(c, book, from, to)?)
            }
            Ok(_) => Err("At most 400 days.".into()),
            Err(e) => Err(e),
        },
        "get_budgets" => Ok(budgets(c, book)?),
        "get_installments" => Ok(installments(c, book)?),
        "get_goals" => Ok(savings(c, book)?),
        _ => Err("There is no such tool.".into()),
    };
    Ok(told.map(Outcome::Answer))
}

fn text<'a>(a: &'a Value, name: &str) -> Option<&'a str> {
    a[name].as_str().map(str::trim).filter(|t| !t.is_empty())
}

fn date(a: &Value, name: &str) -> Told<Option<Date>> {
    let Some(t) = text(a, name) else { return Ok(None) };
    let date: Date = t.parse().map_err(|_| format!("{name} must be a date like 2026-12-24."))?;
    transactions::check_date(date).map_err(|_| format!("{name} is out of range."))?;
    Ok(Some(date))
}

fn range(a: &Value) -> Told<(Date, Date)> {
    match (date(a, "from")?, date(a, "to")?) {
        (Some(from), Some(to)) if from <= to => Ok((from, to)),
        _ => Err("Give from and to, in order.".into()),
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

fn propose(book: &Book, a: &Value) -> Told<Proposed> {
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
    fit_accounts(&mut d, account, target, installments, a["with_interest"] != false);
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
    d: &mut TransactionInput,
    account: &Account,
    target: Option<&Account>,
    installments: u32,
    interest: bool,
) {
    let refund = d.kind == TransactionKind::Expense && d.amount < 0;
    let leaves = d.kind != TransactionKind::Income && !refund;
    d.charges_gmf = leaves && account.currency == Currency::Cop && account.charges_gmf;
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
    fit_accounts(d, account, target, n, interest);
}

/// "COP 25000.00": exact, and never mistaken for cents.
pub fn money(cents: i64, currency: Currency) -> String {
    let sign = if cents < 0 { "-" } else { "" };
    let n = cents.unsigned_abs();
    format!("{} {sign}{}.{:02}", currency.code(), n / 100, n % 100)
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
    let cards: Vec<_> = cards::all(c, book.today)?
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
    let currencies: Vec<_> = summary::by_currency(c, &period, &previous)?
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

fn filter(book: &Book, a: &Value) -> Told<TransactionFilter> {
    let kind = match text(a, "kind") {
        None => None,
        Some(k) => Some(TransactionKind::from_code(k).ok_or("kind is not valid.")?),
    };
    let category = text(a, "category").map(|n| {
        book.category(n, CategoryKind::Expense).or_else(|_| book.category(n, CategoryKind::Income))
    });
    Ok(TransactionFilter {
        text: text(a, "text").map(str::to_owned),
        account_id: text(a, "account").map(|n| book.account(n)).transpose()?.map(|x| x.id.clone()),
        category_id: category.transpose()?.map(|k| k.id.clone()),
        kind,
        from: date(a, "from")?,
        to: date(a, "to")?,
        limit: Some(20),
        ..TransactionFilter::default()
    })
}

fn search(c: &Connection, book: &Book, f: &TransactionFilter) -> ApiResult<Value> {
    // What each kind added up to, without the 4x1000. A transfer counts what left.
    let mut s = c.prepare_cached(&format!(
        "SELECT m.kind, a.currency, count(DISTINCT m.id),
                sum(CASE WHEN m.kind = 'income' THEN p.amount ELSE -p.amount END)
         FROM transactions m JOIN entries p ON p.transaction_id = m.id AND p.role = 'main'
         JOIN accounts a ON a.id = p.account_id
         WHERE {MATCHES} AND (m.kind IN ('income','expense') OR (m.kind = 'transfer' AND p.amount < 0))
         GROUP BY 1, 2 ORDER BY 1, 2"
    ))?;
    let rows = s.query_map(
        named_params! {
            ":from": f.from.map(|d| d.to_string()),
            ":to": f.to.map(|d| d.to_string()),
            ":kind": f.kind.map(TransactionKind::code),
            ":pattern": f.pattern(),
            ":account": f.account_id,
            ":category": f.category_id,
            ":direct": f.direct,
            ":tag": f.tag,
            ":verified": f.verified,
        },
        |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, i64>(2)?, r.get(3)?)),
    )?;
    let mut totals = vec![];
    for r in rows {
        let (kind, currency, count, total) = r?;
        let currency = Currency::from_code(&currency).unwrap_or(Currency::Cop);
        totals.push(json!({ "kind": kind, "count": count, "total": money(total, currency) }));
    }
    let recent: Vec<_> = transactions::show(c, f)?
        .transactions
        .into_iter()
        .map(|t| {
            let first = t.entries.first();
            let account = first.and_then(|p| book.accounts.iter().find(|a| a.id == p.account_id));
            let currency = account.map_or(Currency::Cop, |a| a.currency);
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
    let v = calendar::build(c, from, to, book.today)?;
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
    let v = budgets::build(c, book.today, book.today)?;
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
    for (card, list) in cards::purchases(c, book.today)? {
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
        if cards::settings(c, &a.id)?.is_none() {
            without_terms.push(&a.name);
        }
    }
    let loans: Vec<_> = loans::all(c, book.today)?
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
    let list = goals::build(c, book.today)?;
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

#[cfg(test)]
#[allow(clippy::inconsistent_digit_grouping)]
mod tests {
    use super::*;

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
