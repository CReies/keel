use super::Sqlite;
use crate::sqlite::{stored_date, stored_decimal, stored_quote};
use jiff::civil::Date;
use keel_application::{
    error::{AppError, AppResult, ErrorCode},
    investments::assets::*,
    prices::{AssetPrice, AssetQuote, PriceSource},
    region::RegionReads,
};
use keel_domain::{
    investments::holding::OperationKind,
    money::{Currency, decimal::Decimal},
};
use rusqlite::params;

impl AssetReads for Sqlite<'_> {
    fn assets(&self, account: Option<&str>, id: Option<&str>) -> AppResult<Vec<Stored>> {
        let rows: Vec<Stored> = self.many(
            "SELECT a.id, a.account_id, a.name, a.kind, k.currency, a.fund_code, a.version,
                    coalesce(a.fund_code, a.price_plugin) IS NOT NULL
                      AND coalesce((SELECT failed FROM price_checks WHERE source = a.id), 0),
                    a.price_plugin, a.price_code
             FROM assets a JOIN accounts k ON k.id = a.account_id
             WHERE (?1 IS NULL OR a.account_id = ?1) AND (?2 IS NULL OR a.id = ?2)
             ORDER BY a.name, a.id",
            params![account, id],
            |f| {
                Ok(Stored {
                    id: f.get(0)?,
                    account_id: f.get(1)?,
                    name: f.get(2)?,
                    kind: if f.get_ref(3)?.as_str()? == "fund" {
                        AssetKind::Fund
                    } else {
                        AssetKind::Stock
                    },
                    currency: Currency::from_code(f.get_ref(4)?.as_str()?)
                        .ok_or(rusqlite::Error::InvalidQuery)?,
                    fund_code: f.get(5)?,
                    quote: stored_quote(f, 8)?,
                    version: f.get(6)?,
                    stale: f.get(7)?,
                })
            },
        )?;
        Ok(rows)
    }

    fn operations(&self, asset: &str) -> AppResult<Vec<OperationView>> {
        type Row = (String, i64, String, String, String, i64, i64, Option<String>);
        let rows: Vec<Row> = self.many(
            "SELECT id, version, date, kind, units, amount, fee,
                    CASE WHEN fx_main = ?2 THEN fx END FROM operations
         WHERE asset_id = ?1 ORDER BY date DESC, id DESC",
            [asset, self.region()?.currency.code()],
            |f| {
                Ok((
                    f.get(0)?,
                    f.get(1)?,
                    f.get(2)?,
                    f.get(3)?,
                    f.get(4)?,
                    f.get(5)?,
                    f.get(6)?,
                    f.get(7)?,
                ))
            },
        )?;
        rows.into_iter()
            .map(|(id, version, date, kind, units, amount, fee, fx)| {
                Ok(OperationView {
                    id,
                    version,
                    date: stored_date(&date)?,
                    kind: OperationKind::from_code(&kind)
                        .ok_or_else(|| AppError::Internal(format!("operation kind: {kind}")))?,
                    units: stored_decimal(&units)?,
                    amount,
                    fee,
                    fx: fx.as_deref().map(stored_decimal).transpose()?,
                })
            })
            .collect()
    }

    fn known_prices(&self, id: &str, today: Date, limit: u32) -> AppResult<Vec<AssetPrice>> {
        let rows: Vec<(String, String, String)> = self.many(
            "SELECT date, price, source FROM asset_prices WHERE asset_id = ?1 AND date <= ?2
         ORDER BY date DESC LIMIT ?3",
            params![id, today.to_string(), limit],
            |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?)),
        )?;
        rows.into_iter()
            .map(|(date, price, source)| {
                Ok(AssetPrice {
                    date: stored_date(&date)?,
                    price: stored_decimal(&price)?,
                    source: PriceSource::from_code(&source),
                })
            })
            .collect()
    }

    fn has_asset(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM assets WHERE id = ?1", [id])
    }

    fn has_operations(&self, id: &str) -> AppResult<bool> {
        self.exists("SELECT 1 FROM operations WHERE asset_id = ?1", [id])
    }

    fn operation_version(&self, operation: &str) -> AppResult<Option<(String, i64)>> {
        self.one("SELECT asset_id, version FROM operations WHERE id = ?1", [operation], |f| {
            Ok((f.get(0)?, f.get(1)?))
        })
    }
}

impl AssetWrites for Sqlite<'_> {
    fn insert_asset(
        &self,
        id: &str,
        account: &str,
        name: &str,
        d: &NewAsset,
        now: i64,
    ) -> AppResult<()> {
        self.run_unique(
            "INSERT INTO assets
               (id, account_id, name, kind, fund_code, price_plugin, price_code, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)",
            params![
                id,
                account,
                name,
                d.kind.code(),
                d.fund_code,
                d.quote.as_ref().map(|q| &q.plugin),
                d.quote.as_ref().map(|q| &q.code),
                now
            ],
            ErrorCode::AssetNameTaken,
        )?;

        Ok(())
    }

    fn clear_prices(&self, id: &str) -> AppResult<()> {
        self.run("DELETE FROM asset_prices WHERE asset_id = ?1 AND source = 'official'", [id])?;
        self.run("DELETE FROM price_checks WHERE source = ?1", [id])?;

        Ok(())
    }

    fn edit_asset(
        &self,
        id: &str,
        name: &str,
        d: &AssetEdit,
        quote: Option<&AssetQuote>,
    ) -> AppResult<()> {
        self.run_unique(
            "UPDATE assets SET name = ?2, kind = ?3, fund_code = ?4, price_plugin = ?5,
                    price_code = ?6, version = version + 1
             WHERE id = ?1",
            params![
                id,
                name,
                d.kind.code(),
                d.fund_code,
                quote.map(|q| &q.plugin),
                quote.map(|q| &q.code)
            ],
            ErrorCode::AssetNameTaken,
        )?;

        Ok(())
    }

    fn remove_asset(&self, id: &str) -> AppResult<()> {
        self.run("DELETE FROM assets WHERE id = ?1", [id])?;
        self.run("DELETE FROM price_checks WHERE source = ?1", [id])?;

        Ok(())
    }

    fn save_operation(
        &self,
        id: &str,
        operation: &str,
        d: &OperationInput,
        fx: Option<Decimal>,
        now: i64,
    ) -> AppResult<()> {
        self.run(
            "INSERT INTO operations (id, asset_id, date, kind, units, amount, fee, fx, fx_main, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)
             ON CONFLICT DO UPDATE SET date = excluded.date, kind = excluded.kind,
               units = excluded.units, amount = excluded.amount, fee = excluded.fee,
               fx = excluded.fx, fx_main = excluded.fx_main, version = version + 1",
            params![
                operation,
                id,
                d.date.to_string(),
                d.kind.code(),
                d.units.to_string(),
                d.amount,
                d.fee,
                fx.map(|x| x.to_string()),
                self.region()?.currency.code(),
                now
            ],
        )?;

        Ok(())
    }

    fn remove_operation(&self, id: &str, operation: &str, version: i64) -> AppResult<usize> {
        self.run(
            "DELETE FROM operations WHERE id = ?1 AND asset_id = ?2 AND version = ?3",
            params![operation, id, version],
        )
    }

    fn save_asset_price(&self, id: &str, d: &AssetPriceInput) -> AppResult<()> {
        self.run(
            "INSERT INTO asset_prices VALUES (?1, ?2, ?3, 'manual')
             ON CONFLICT DO UPDATE SET price = excluded.price, source = 'manual'",
            params![id, d.date.to_string(), d.price.to_string()],
        )?;

        Ok(())
    }

    fn remove_asset_price(&self, id: &str, date: Date) -> AppResult<()> {
        self.run(
            "DELETE FROM asset_prices WHERE asset_id = ?1 AND date = ?2 AND source = 'manual'",
            [id, &date.to_string()],
        )?;

        Ok(())
    }
}
