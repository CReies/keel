use super::*;
use crate::region::{Region, RegionReads};
use jiff::civil::{Date, date};
use keel_domain::money::Currency;
use std::cell::Cell;
use std::collections::HashMap;

#[derive(Default)]
struct Store {
    total: i64,
    edits: Cell<usize>,
    releases: Cell<usize>,
}

impl AccountBalances for Store {
    fn has_account(&self, _: &str) -> AppResult<bool> {
        Ok(true)
    }
    fn accounts(&self, _: Date, _: Option<&str>) -> AppResult<Vec<Account>> {
        Ok(vec![Account {
            id: "bank".into(),
            name: "Bank".into(),
            kind: AccountKind::Bank,
            loan: None,
            currency: Currency::Usd,
            charges_gmf: false,
            archived: false,
            version: 1,
            balance: 0,
            value: 0,
            transactions: 2,
            closed_until: None,
            closed_change: 0,
        }])
    }
    fn revaluations(&self, _: Option<&str>, _: Date) -> AppResult<HashMap<String, i64>> {
        Ok(HashMap::new())
    }
    fn account_total(&self, _: &str) -> AppResult<i64> {
        Ok(self.total)
    }
    fn has_investments(&self, _: &str) -> AppResult<bool> {
        Ok(false)
    }
}

impl RegionReads for Store {
    fn chosen_region(&self) -> AppResult<Option<Region>> {
        Ok(None)
    }
}

impl AccountWrites for Store {
    fn add_account(&self, _: &NewAccount, _: &str, _: bool) -> AppResult<()> {
        unreachable!()
    }
    fn edit_account(
        &self,
        id: &str,
        _: &AccountEdit,
        name: &str,
        charges_gmf: bool,
    ) -> AppResult<()> {
        assert_eq!(id, "bank");
        assert_eq!(name, "New name");
        assert!(!charges_gmf);
        self.edits.set(self.edits.get() + 1);
        Ok(())
    }
    fn release_shares(&self, id: &str) -> AppResult<()> {
        assert_eq!(id, "bank");
        self.releases.set(self.releases.get() + 1);
        Ok(())
    }
}

#[test]
fn archiving_checks_future_entries_before_releasing_shares() {
    let mut store = Store { total: 1, ..Store::default() };
    let d = AccountEdit {
        version: 1,
        name: " New name ".into(),
        kind: AccountKind::Bank,
        charges_gmf: true,
        archived: true,
    };
    let today = date(2027, 4, 10);
    assert!(matches!(
        edit(&store, "bank", &d, today),
        Err(AppError::Invalid(ErrorCode::AccountHasBalance))
    ));
    assert_eq!((store.edits.get(), store.releases.get()), (0, 0));
    store.total = 0;
    assert!(edit(&store, "bank", &d, today).is_ok());
    assert_eq!((store.edits.get(), store.releases.get()), (1, 1));
}
