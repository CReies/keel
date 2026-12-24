use crate::error::{ApiError, ApiResult, ErrorCode, is_duplicate};
use crate::transactions::{self, check_id};
use crate::web::JsonBody;
use crate::{AppState, goals, investments};
use axum::{
    Json,
    extract::{Path, State},
};
use jiff::civil::Date;
use keel_core::{
    loan::LoanDirection,
    money::{Currency, sum},
    transaction::{self, TransactionKind},
};
use rusqlite::{Connection, OptionalExtension, Row, params};
use serde::{Deserialize, Serialize};
use ts_rs::TS;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(export)]
pub enum AccountKind {
    Bank,
    Wallet,
    Cash,
    Platform,
    Card,
    /// CDT, funds and stocks.
    Investment,
    /// Given or received. It is only created and edited from the loans.
    Loan,
}

impl AccountKind {
    /// Those that can be told apart by their columns.
    const ALL: [Self; 6] =
        [Self::Bank, Self::Wallet, Self::Cash, Self::Platform, Self::Card, Self::Investment];

    /// The `kind` and `role` columns it is stored with.
    fn columns(self) -> (&'static str, &'static str) {
        match self {
            Self::Bank => ("bank", "available"),
            Self::Wallet => ("wallet", "available"),
            Self::Cash => ("cash", "available"),
            Self::Platform => ("platform", "available"),
            Self::Card => ("bank", "card"),
            Self::Investment => ("platform", "investment"),
            Self::Loan => ("platform", "available"),
        }
    }
}

#[derive(Debug, Serialize, TS)]
#[ts(export)]
pub struct Account {
    pub id: String,
    pub name: String,
    pub kind: AccountKind,
    pub loan: Option<LoanDirection>,
    pub currency: Currency,
    pub charges_gmf: bool,
    pub archived: bool,
    pub version: i64,
    /// Sum of its entries up to today, in cents.
    pub balance: i64,
    /// What it is worth today. It only differs from the balance in an investment.
    pub value: i64,
    pub transactions: i64,
    pub closed_until: Option<String>,
    /// How much the balance moved as of the last closing date. Zero if nothing earlier changed.
    pub closed_change: i64,
}

#[derive(Clone, Deserialize, TS)]
#[ts(export)]
pub struct NewAccount {
    pub id: String,
    pub name: String,
    pub kind: AccountKind,
    pub currency: Currency,
    pub charges_gmf: bool,
    pub opening_balance: i64,
    #[ts(type = "string")]
    pub opening_date: Date,
}

#[derive(Deserialize, TS)]
#[ts(export)]
pub struct AccountEdit {
    version: i64,
    name: String,
    kind: AccountKind,
    charges_gmf: bool,
    archived: bool,
}

const QUERY: &str = "
  SELECT c.id, c.name, c.kind, c.currency, c.charges_gmf, c.archived, c.version,
         coalesce(sum(p.amount) FILTER (WHERE coalesce(p.date, m.date) <= ?1), 0),
         count(DISTINCT m.id), c.role, z.date,
         coalesce(sum(p.amount) FILTER (WHERE coalesce(p.date, m.date) <= z.date), 0) - z.balance,
         l.direction
  FROM accounts c
  LEFT JOIN loans l ON l.account_id = c.id
  LEFT JOIN closings z ON z.account_id = c.id
    AND z.date = (SELECT max(date) FROM closings WHERE account_id = c.id)
  LEFT JOIN (entries p JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL)
    ON p.account_id = c.id
  WHERE ?2 IS NULL OR c.id = ?2
  GROUP BY c.id ORDER BY c.archived, c.position, c.name";

fn read_row(f: &Row) -> rusqlite::Result<Account> {
    let (kind, role): (String, String) = (f.get(2)?, f.get(9)?);
    let loan: Option<String> = f.get(12)?;
    let loan = loan.as_deref().and_then(LoanDirection::from_code);
    let by_columns = || AccountKind::ALL.into_iter().find(|t| t.columns() == (&kind, &role));
    Ok(Account {
        id: f.get(0)?,
        name: f.get(1)?,
        kind: loan
            .map(|_| AccountKind::Loan)
            .or_else(by_columns)
            .ok_or(rusqlite::Error::InvalidQuery)?,
        loan,
        currency: currency(f, 3)?,
        charges_gmf: f.get(4)?,
        archived: f.get(5)?,
        version: f.get(6)?,
        balance: f.get(7)?,
        value: f.get(7)?,
        transactions: f.get(8)?,
        closed_until: f.get(10)?,
        closed_change: f.get::<_, Option<i64>>(11)?.unwrap_or(0),
    })
}

fn currency(f: &Row, i: usize) -> rusqlite::Result<Currency> {
    Currency::from_code(f.get_ref(i)?.as_str()?).ok_or(rusqlite::Error::InvalidQuery)
}

pub fn find(c: &Connection, id: &str, today: Date) -> ApiResult<Account> {
    let account = c
        .query_row(QUERY, params![today.to_string(), id], read_row)
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::AccountNotFound))?;
    let mut one = [account];
    if one[0].kind == AccountKind::Investment {
        revalue(c, &mut one, Some(id), today)?;
    }
    let [account] = one;
    Ok(account)
}

fn revalue(c: &Connection, list: &mut [Account], id: Option<&str>, today: Date) -> ApiResult<()> {
    let extra = investments::revaluations(c, id, today)?;
    for a in list {
        a.value = sum([a.balance, extra.get(&a.id).copied().unwrap_or(0)])?;
    }
    Ok(())
}

/// What the transaction rules need. Rejects archived accounts.
pub fn for_rules(c: &Connection, id: &str) -> ApiResult<transaction::Account> {
    let (currency, archived) = c
        .prepare_cached("SELECT currency, archived FROM accounts WHERE id = ?1")?
        .query_row([id], |f| Ok((currency(f, 0)?, f.get::<_, bool>(1)?)))
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::AccountNotFound))?;
    if archived {
        return Err(ApiError::Invalid(ErrorCode::AccountArchived));
    }
    Ok(transaction::Account { id: id.to_owned(), currency })
}

pub fn check_name(name: &str) -> ApiResult<String> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > 60 {
        return Err(ApiError::Invalid(ErrorCode::NameLength));
    }
    Ok(name.to_owned())
}

pub fn save_unique(r: rusqlite::Result<usize>) -> ApiResult<usize> {
    r.map_err(|e| {
        if is_duplicate(&e) { ApiError::Conflict(ErrorCode::AccountNameTaken) } else { e.into() }
    })
}

pub async fn list(State(e): State<AppState>) -> ApiResult<Json<Vec<Account>>> {
    let today = e.clock.today();
    e.db.read(move |c| Ok(Json(all(c, today)?))).await
}

pub fn all(c: &Connection, today: Date) -> ApiResult<Vec<Account>> {
    let mut s = c.prepare_cached(QUERY)?;
    let rows = s.query_map(params![today.to_string(), None::<String>], read_row)?;
    let mut list = rows.collect::<Result<Vec<_>, _>>()?;
    revalue(c, &mut list, None, today)?;
    Ok(list)
}

pub async fn create(
    State(e): State<AppState>,
    JsonBody(d): JsonBody<NewAccount>,
) -> ApiResult<Json<Account>> {
    let mut d = d;
    d.id = check_id(&d.id)?;
    if d.kind == AccountKind::Loan {
        return Err(ApiError::Invalid(ErrorCode::InvalidData));
    }
    let (today, now) = (e.clock.today(), e.clock.seconds());
    // Its exchange rate is needed from now on.
    if d.currency != Currency::Cop {
        e.price_wanted.notify_one();
    }
    e.db.write(move |c| {
        let exists = c.prepare_cached("SELECT 1 FROM accounts WHERE id = ?1")?.exists([&d.id])?;
        if !exists {
            insert(c, &d, now)?;
        }
        Ok(Json(find(c, &d.id, today)?))
    })
    .await
}

/// Creates the account and its opening balance. Must run inside a transaction.
pub fn insert(c: &Connection, d: &NewAccount, now: i64) -> ApiResult<()> {
    let name = check_name(&d.name)?;
    let (kind, role) = d.kind.columns();
    save_unique(c.execute(
        "INSERT INTO accounts (id, name, kind, currency, charges_gmf, role, position)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, (SELECT coalesce(max(position), 0) + 1 FROM accounts))",
        params![
            d.id,
            name,
            kind,
            d.currency.code(),
            d.charges_gmf && d.currency == Currency::Cop,
            role
        ],
    ))?;
    // The opening shares its identifier with its account: there is only one, even if it is zero.
    let opening = transactions::TransactionInput {
        description: "Saldo inicial".into(),
        ..transactions::TransactionInput::new(
            d.id.clone(),
            d.opening_date,
            TransactionKind::Opening,
            d.id.clone(),
            d.opening_balance,
        )
    };
    transactions::insert(c, &opening, now)
}

pub async fn edit(
    State(e): State<AppState>,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<AccountEdit>,
) -> ApiResult<Json<Account>> {
    let name = check_name(&d.name)?;
    let today = e.clock.today();
    e.db.write(move |c| {
        let current = find(c, &id, today)?;
        if current.version != d.version {
            return Err(ApiError::Conflict(ErrorCode::AccountChanged));
        }
        if (d.kind == AccountKind::Loan) != (current.kind == AccountKind::Loan) {
            return Err(ApiError::Invalid(ErrorCode::InvalidData));
        }
        let total: i64 = c.query_row(
            "SELECT coalesce(sum(p.amount), 0) FROM entries p
             JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
             WHERE p.account_id = ?1",
            [&id],
            |f| f.get(0),
        )?;
        let holds = investments::is_holder(c, &id)?;
        if holds && d.kind != AccountKind::Investment {
            return Err(ApiError::Invalid(ErrorCode::AccountHasInvestments));
        }
        // What was gained makes the entries of an investment not add up to zero.
        let has_money = current.value != 0 || (!holds && total != 0);
        if d.archived && !current.archived && has_money {
            return Err(ApiError::Invalid(ErrorCode::AccountHasBalance));
        }
        save_unique(c.execute(
            "UPDATE accounts SET name = ?2, kind = ?3, charges_gmf = ?4, archived = ?5, role = ?6,
                    version = version + 1 WHERE id = ?1",
            params![
                id,
                name,
                d.kind.columns().0,
                d.charges_gmf && current.currency == Currency::Cop,
                d.archived,
                d.kind.columns().1
            ],
        ))?;
        if d.archived || d.kind == AccountKind::Card {
            goals::release(c, &id)?;
        }
        Ok(Json(find(c, &id, today)?))
    })
    .await
}
