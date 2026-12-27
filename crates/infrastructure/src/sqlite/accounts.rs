use super::Sqlite;
use jiff::civil::Date;
use keel_application::accounts::{
    Account, AccountBalances, AccountEdit, AccountKind, AccountReads, AccountWrites, NewAccount,
};
use keel_application::error::{AppResult, ErrorCode};
use keel_application::investments;
use keel_domain::loans::LoanDirection;
use keel_domain::money::Currency;
use keel_domain::transactions as entries;
use rusqlite::{Row, params};
use std::collections::HashMap;

impl AccountReads for Sqlite<'_> {
    fn account_for_rules(&self, id: &str) -> AppResult<Option<(entries::Account, bool)>> {
        self.one("SELECT currency, archived FROM accounts WHERE id = ?1", [id], |f| {
            Ok((entries::Account { id: id.to_owned(), currency: currency(f, 0)? }, f.get(1)?))
        })
    }
}

fn currency(f: &Row, i: usize) -> rusqlite::Result<Currency> {
    Currency::from_code(f.get_ref(i)?.as_str()?).ok_or(rusqlite::Error::InvalidQuery)
}

trait Columns: Sized {
    const ALL: [Self; 6];
    fn columns(self) -> (&'static str, &'static str);
}

impl Columns for AccountKind {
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

impl AccountBalances for Sqlite<'_> {
    fn has_account(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM accounts WHERE id = ?1", [id])
    }

    fn accounts(&self, today: Date, id: Option<&str>) -> AppResult<Vec<Account>> {
        self.many(QUERY, params![today.to_string(), id], read_row)
    }

    fn revaluations(&self, id: Option<&str>, today: Date) -> AppResult<HashMap<String, i64>> {
        investments::revaluations(self, id, today)
    }

    fn account_total(&self, id: &str) -> AppResult<i64> {
        let sql = "SELECT coalesce(sum(p.amount), 0) FROM entries p
             JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
             WHERE p.account_id = ?1";
        Ok(self.one(sql, [id], |f| f.get(0))?.unwrap_or(0))
    }

    fn has_investments(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM cdts WHERE account_id = ?1 UNION ALL SELECT 1 FROM assets WHERE account_id = ?1", [id])
    }
}

impl AccountWrites for Sqlite<'_> {
    fn add_account(&self, d: &NewAccount, name: &str, charges_gmf: bool) -> AppResult<()> {
        let (kind, role) = d.kind.columns();
        let sql="INSERT INTO accounts (id, name, kind, currency, charges_gmf, role, position)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, (SELECT coalesce(max(position), 0) + 1 FROM accounts))";
        self.run_unique(
            sql,
            params![d.id, name, kind, d.currency.code(), charges_gmf, role],
            ErrorCode::AccountNameTaken,
        )
    }

    fn edit_account(
        &self,
        id: &str,
        d: &AccountEdit,
        name: &str,
        charges_gmf: bool,
    ) -> AppResult<()> {
        let (kind, role) = d.kind.columns();
        let sql =
            "UPDATE accounts SET name = ?2, kind = ?3, charges_gmf = ?4, archived = ?5, role = ?6,
                    version = version + 1 WHERE id = ?1";
        self.run_unique(
            sql,
            params![id, name, kind, charges_gmf, d.archived, role],
            ErrorCode::AccountNameTaken,
        )
    }

    fn release_shares(&self, id: &str) -> AppResult<()> {
        super::goals::release(self, id)
    }
}
