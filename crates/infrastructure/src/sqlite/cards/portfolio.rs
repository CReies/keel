use super::{Sqlite, read_detail};
use crate::{
    error::{ApiError, ApiResult},
    sqlite::stored_date,
};
use keel_application::{
    cards::{CardInput, CardSettings, PortfolioReads, PortfolioWrites},
    error::AppResult,
};
use keel_domain::{
    cards::{
        CardRates,
        book::{Movement, RealStatement, Saved},
    },
    money::rate::{DatedRate, Rate},
    transactions::TransactionKind,
};
use rusqlite::{Connection, OptionalExtension, params};
pub fn settings(c: &Connection, account_id: &str) -> ApiResult<Option<CardSettings>> {
    let row: Option<(i64, i64, String, String)> = c
        .prepare_cached(
            "SELECT version, credit_limit, last4, terms FROM cards WHERE account_id = ?1",
        )?
        .query_row([account_id], |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?)))
        .optional()?;
    let Some((version, credit_limit, last4, terms)) = row else { return Ok(None) };
    let terms = serde_json::from_str(&terms).map_err(|e| ApiError::Internal(e.to_string()))?;
    let mut rates = CardRates::default();
    let mut s = c.prepare_cached(
        "SELECT kind, from_date, annual FROM card_rates WHERE account_id = ?1 ORDER BY from_date",
    )?;
    let list: Vec<(String, String, String)> = s
        .query_map([account_id], |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?)))?
        .collect::<Result<_, _>>()?;
    for (kind, from, annual) in list {
        let rate = DatedRate { from: stored_date(&from)?, annual: stored_rate(&annual)? };
        match kind.as_str() {
            "advance" => rates.advance.push(rate),
            "late" => rates.late.push(rate),
            _ => rates.purchase.push(rate),
        }
    }
    Ok(Some(CardSettings { version, credit_limit, last4, terms, rates }))
}

fn stored_rate(text: &str) -> ApiResult<Rate> {
    Rate::parse(text).ok_or_else(|| ApiError::Internal(format!("stored rate: {text}")))
}

/// Saves the terms of a card. Must run inside a transaction.
fn save(c: &Connection, id: &str, d: &CardInput, import_id: Option<&str>) -> ApiResult<()> {
    let last4 = d.last4.trim();
    let terms = serde_json::to_string(&d.terms).map_err(|e| ApiError::Internal(e.to_string()))?;
    Sqlite(c).run(
        "INSERT INTO cards (account_id, credit_limit, last4, terms, import_id)
         VALUES (?1, ?2, ?3, ?4, ?5)
         ON CONFLICT DO UPDATE SET credit_limit = excluded.credit_limit, last4 = excluded.last4,
           terms = excluded.terms, import_id = excluded.import_id, version = version + 1",
        params![id, d.credit_limit, last4, terms, import_id],
    )?;
    Sqlite(c).run("DELETE FROM card_rates WHERE account_id = ?1", [id])?;
    let mut s = c.prepare_cached(
        "INSERT INTO card_rates (account_id, kind, from_date, annual) VALUES (?1, ?2, ?3, ?4)
         ON CONFLICT DO UPDATE SET annual = excluded.annual",
    )?;
    for (kind, list) in
        [("purchase", &d.rates.purchase), ("advance", &d.rates.advance), ("late", &d.rates.late)]
    {
        for r in list {
            s.execute(params![id, kind, r.from.to_string(), r.annual.to_string()])?;
        }
    }
    Ok(())
}

fn movements(c: &Connection, id: &str) -> ApiResult<Vec<Movement>> {
    let mut events = vec![];
    let mut s = c.prepare_cached(
        "SELECT m.id, max(coalesce(p.date, m.date)), sum(p.amount), m.kind, m.description,
                    d.nature, d.installments, d.with_interest, d.annual_rate, d.target_id
             FROM entries p JOIN transactions m ON m.id = p.transaction_id AND m.deleted_at IS NULL
             LEFT JOIN card_details d ON d.transaction_id = m.id
             WHERE p.account_id = ?1 GROUP BY m.id HAVING sum(p.amount) <> 0 ORDER BY 2, m.id",
    )?;
    let mut rows = s.query([id])?;
    while let Some(f) = rows.next()? {
        let (tx, date): (String, String) = (f.get(0)?, f.get(1)?);
        let (amount, kind): (i64, String) = (f.get(2)?, f.get(3)?);
        let kind = TransactionKind::from_code(&kind);
        let detail = match f.get_ref(5)? {
            rusqlite::types::ValueRef::Null => None,
            _ => Some(read_detail(f, 5)?),
        };
        events.push(Movement {
            id: tx,
            date: stored_date(&date)?,
            amount,
            kind,
            description: f.get(4)?,
            detail,
        });
    }
    Ok(events)
}
fn load_statements(c: &Connection, id: &str) -> ApiResult<Vec<Saved>> {
    let mut s = c.prepare_cached(
        "SELECT from_date, cutoff, due, minimum, total, alternative, interest, late_interest,
                import_id IS NOT NULL
         FROM card_statements WHERE account_id = ?1 ORDER BY cutoff",
    )?;
    let mut lines = c.prepare_cached(
        "SELECT transaction_id, line FROM card_lines
         WHERE account_id = ?1 AND cutoff = ?2 ORDER BY position",
    )?;
    let mut rows = s.query([id])?;
    let mut all = vec![];
    while let Some(f) = rows.next()? {
        let (from, cutoff, due): (Option<String>, String, String) =
            (f.get(0)?, f.get(1)?, f.get(2)?);
        let stored: Vec<(Option<String>, String)> = lines
            .query_map([id, &cutoff], |x| Ok((x.get(0)?, x.get(1)?)))?
            .collect::<Result<_, _>>()?;
        let lines = stored
            .into_iter()
            .map(|(tx, line)| {
                let line =
                    serde_json::from_str(&line).map_err(|e| ApiError::Internal(e.to_string()))?;
                Ok((tx, line))
            })
            .collect::<ApiResult<_>>()?;
        all.push(Saved {
            from: from.as_deref().map(stored_date).transpose()?,
            cutoff: stored_date(&cutoff)?,
            real: RealStatement {
                due: stored_date(&due)?,
                minimum: f.get(3)?,
                total: f.get(4)?,
                alternative: f.get(5)?,
                interest: f.get(6)?,
                late_interest: f.get(7)?,
                imported: f.get(8)?,
                follows_gap: false,
            },
            lines,
        });
    }
    Ok(all)
}

impl PortfolioReads for Sqlite<'_> {
    fn card_settings(&self, id: &str) -> AppResult<Option<CardSettings>> {
        Ok(settings(self.0, id)?)
    }

    fn card_movements(&self, id: &str) -> AppResult<Vec<Movement>> {
        Ok(movements(self.0, id)?)
    }

    fn card_statements(&self, id: &str) -> AppResult<Vec<Saved>> {
        Ok(load_statements(self.0, id)?)
    }
}

impl PortfolioWrites for Sqlite<'_> {
    fn replace_card_terms(
        &self,
        id: &str,
        d: &CardInput,
        import_id: Option<&str>,
    ) -> AppResult<()> {
        save(self.0, id, d, import_id)?;
        Ok(())
    }
}
