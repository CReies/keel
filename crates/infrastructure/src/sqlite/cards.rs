use super::Sqlite;
use keel_application::cards::{CardDetail, CardReads, CardWrites};
use keel_application::error::AppResult;
use keel_domain::cards::CardNature;
use keel_domain::money::rate::Rate;
use rusqlite::{Row, params};

impl CardReads for Sqlite<'_> {
    fn is_card(&self, account: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM accounts WHERE id = ?1 AND role = 'card'", [account])
    }
}

impl CardWrites for Sqlite<'_> {
    fn save_card_detail(&self, transaction: &str, d: &CardDetail) -> AppResult<()> {
        self.write_detail(transaction, d, None)
    }
}

impl Sqlite<'_> {
    pub(super) fn card_detail(&self, transaction: &str) -> AppResult<Option<CardDetail>> {
        let sql = "SELECT nature, installments, with_interest, annual_rate, target_id
             FROM card_details WHERE transaction_id = ?1";
        self.one(sql, [transaction], |f| read_detail(f, 0))
    }

    /// With the import that brought it, if it was one.
    pub(crate) fn write_detail(
        &self,
        transaction: &str,
        d: &CardDetail,
        import: Option<&str>,
    ) -> AppResult<()> {
        let sql = "INSERT OR REPLACE INTO card_details
           (transaction_id, nature, installments, with_interest, annual_rate, target_id, import_id)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)";
        let rate = d.annual_rate.map(|r| r.to_string());
        let (nature, target) = (d.nature.code(), &d.target_id);
        let row =
            params![transaction, nature, d.installments, d.with_interest, rate, target, import];
        self.run(sql, row)?;
        Ok(())
    }
}

pub fn read_detail(f: &Row, i: usize) -> rusqlite::Result<CardDetail> {
    let wrong = || rusqlite::Error::InvalidQuery;
    let rate: Option<String> = f.get(i + 3)?;
    Ok(CardDetail {
        nature: CardNature::from_code(f.get_ref(i)?.as_str()?).ok_or_else(wrong)?,
        installments: f.get(i + 1)?,
        with_interest: f.get(i + 2)?,
        annual_rate: rate.map(|r| Rate::parse(&r).ok_or_else(wrong)).transpose()?,
        target_id: f.get(i + 4)?,
    })
}

mod portfolio;

mod statements;
