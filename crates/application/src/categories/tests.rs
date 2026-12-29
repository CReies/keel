//! The rules, over categories and limits kept in memory. All data is made up.

use super::*;
use crate::region::Region;
use jiff::civil::date;
use keel_domain::money::Currency;
use std::cell::RefCell;
use std::collections::HashMap;

const TODAY: Date = date(2027, 3, 15);

/// A limit in pesos: the category, the month from which it applies and how much.
type Limit = (&'static str, Date, i64);

#[derive(Default)]
struct Fake {
    categories: RefCell<Vec<Category>>,
    limits: Vec<Limit>,
    region: Option<Region>,
    used: bool,
}

impl RegionReads for Fake {
    fn chosen_region(&self) -> AppResult<Option<Region>> {
        Ok(self.region.clone())
    }
}

impl Fake {
    /// `daily` with `market` inside, `home`, `salary` and the one of the system.
    fn new() -> Self {
        let of = |id: &str, kind, parent: Option<&str>| Category {
            id: id.into(),
            name: id.into(),
            kind,
            parent_id: parent.map(Into::into),
            archived: false,
            system: id == GMF,
        };
        let categories = RefCell::new(vec![
            of("daily", CategoryKind::Expense, None),
            of("market", CategoryKind::Expense, Some("daily")),
            of("home", CategoryKind::Expense, None),
            of("salary", CategoryKind::Income, None),
            of(GMF, CategoryKind::Expense, None),
        ]);
        Self { categories, ..Self::default() }
    }

    fn with_limits(limits: &[Limit]) -> Self {
        Self { limits: limits.to_vec(), ..Self::new() }
    }

    fn change(&self, id: &str, f: impl FnOnce(&mut Category)) {
        f(self.categories.borrow_mut().iter_mut().find(|c| c.id == id).unwrap());
    }

    fn parent_of(&self, id: &str) -> Option<String> {
        self.category(id).unwrap().unwrap().parent_id
    }
}

impl CategoryReads for Fake {
    fn categories(&self) -> AppResult<Vec<Category>> {
        Ok(self.categories.borrow().clone())
    }

    fn category(&self, id: &str) -> AppResult<Option<Category>> {
        Ok(self.categories.borrow().iter().find(|c| c.id == id).cloned())
    }

    fn has_subcategories(&self, id: &str) -> AppResult<bool> {
        Ok(self.categories.borrow().iter().any(|c| c.parent_id.as_deref() == Some(id)))
    }

    fn is_used(&self, _: &str) -> AppResult<bool> {
        Ok(self.used)
    }
}

impl CategoryWrites for Fake {
    fn add_category(&self, category: &Category) -> AppResult<()> {
        let place = |c: &Category| (c.kind, c.parent_id.clone(), c.name.to_lowercase());
        if self.categories.borrow().iter().any(|c| place(c) == place(category)) {
            return Err(AppError::Conflict(ErrorCode::CategoryNameTaken));
        }
        self.categories.borrow_mut().push(category.clone());
        Ok(())
    }

    fn edit_category(&self, id: &str, name: &str, archived: bool) -> AppResult<()> {
        self.change(id, |c| (c.name, c.archived) = (name.into(), archived));
        Ok(())
    }

    fn move_category(&self, id: &str, parent: Option<&str>) -> AppResult<()> {
        self.change(id, |c| c.parent_id = parent.map(Into::into));
        Ok(())
    }
}

impl BudgetReads for Fake {
    fn budget_currencies(&self) -> AppResult<Vec<Currency>> {
        Ok(vec![Currency::Cop])
    }

    fn limits(&self, currency: Currency, month: Date) -> AppResult<HashMap<String, i64>> {
        let mut own = self.limits.clone();
        own.retain(|(_, from, _)| currency == Currency::Cop && *from <= month);
        own.sort_by_key(|(_, from, _)| *from);
        Ok(own.into_iter().map(|(id, _, amount)| (id.into(), amount)).collect())
    }

    fn later_changes(&self, _: Currency, after: Date) -> AppResult<Vec<Date>> {
        Ok(self.limits.iter().map(|(_, from, _)| *from).filter(|from| *from > after).collect())
    }
}

fn code<T>(r: AppResult<T>) -> ErrorCode {
    match r.err().unwrap() {
        AppError::Invalid(code) | AppError::NotFound(code) | AppError::Conflict(code) => code,
        other => panic!("{other}"),
    }
}

fn new(name: &str, kind: CategoryKind, parent: Option<&str>) -> NewCategory {
    NewCategory { name: name.into(), kind, parent_id: parent.map(Into::into) }
}

#[test]
fn the_one_of_the_tax_is_only_shown_where_it_is_paid() {
    let shown = |s: &Fake| list(s).unwrap().iter().any(|c| c.id == GMF);
    assert!(shown(&Fake::new()));
    let without = || Some(Region { tax: None, ..Region::default() });
    assert!(!shown(&Fake { region: without(), ..Fake::new() }));
    // What was charged before is still somewhere.
    assert!(shown(&Fake { region: without(), used: true, ..Fake::new() }));
}

#[test]
fn a_new_one_goes_inside_a_main_one_of_its_kind() {
    let s = Fake::new();
    let taxi = create(&s, &new("  Taxi ", CategoryKind::Expense, Some("daily"))).unwrap();
    assert_eq!((taxi.name.as_str(), taxi.parent_id.as_deref()), ("Taxi", Some("daily")));
    assert_eq!(s.parent_of(&taxi.id).as_deref(), Some("daily"));

    let fails = |name: &str, kind, parent| code(create(&s, &new(name, kind, parent)));
    let expense = CategoryKind::Expense;
    let count = s.categories.borrow().len();
    assert_eq!(fails("x", expense, Some("market")), ErrorCode::InvalidParentCategory);
    assert_eq!(fails("x", expense, Some("salary")), ErrorCode::InvalidParentCategory);
    assert_eq!(fails("x", expense, Some("nothing")), ErrorCode::CategoryNotFound);
    assert_eq!(fails(" ", expense, None), ErrorCode::NameLength);
    assert_eq!(fails(&"é".repeat(61), expense, None), ErrorCode::NameLength);
    assert_eq!(fails("home", expense, None), ErrorCode::CategoryNameTaken);
    assert_eq!(s.categories.borrow().len(), count);
}

#[test]
fn an_edit_moves_it_only_if_it_says_where() {
    let s = Fake::new();
    let change = |place| CategoryEdit { name: "Food".into(), archived: true, place };
    let food = edit(&s, "market", &change(None), TODAY).unwrap();
    assert_eq!((food.name.as_str(), food.archived), ("Food", true));
    assert_eq!(food.parent_id.as_deref(), Some("daily"));
    let food = edit(&s, "market", &change(Some(CategoryPlace { parent_id: None })), TODAY).unwrap();
    assert_eq!(food.parent_id, None);
    assert_eq!(code(edit(&s, GMF, &change(None), TODAY)), ErrorCode::SystemCategory);
}

#[test]
fn it_only_moves_where_it_fits() {
    let s = Fake::new();
    let fails = |id, parent| code(relocate(&s, id, parent, TODAY));
    assert_eq!(fails("daily", Some("home")), ErrorCode::CategoryHasChildren);
    assert_eq!(fails("home", Some("home")), ErrorCode::CategoryHasChildren);
    assert_eq!(fails("home", Some("market")), ErrorCode::InvalidParentCategory);
    assert_eq!(fails(GMF, Some("home")), ErrorCode::SystemCategory);
    relocate(&s, "market", Some("home"), TODAY).unwrap();
    assert_eq!(s.parent_of("market").as_deref(), Some("home"));
}

#[test]
fn a_move_respects_the_budgets_from_this_month_on() {
    let past = [("home", date(2027, 1, 1), 100), ("market", date(2027, 1, 1), 200)];
    let now = [("market", date(2027, 3, 1), 80)];
    let later = [("market", date(2027, 6, 1), 101)];
    let to_home =
        |limits: &[Limit]| relocate(&Fake::with_limits(limits), "market", Some("home"), TODAY);
    assert_eq!(code(to_home(&past)), ErrorCode::BudgetExceedsParent);
    // What did not fit in a month that ended does not stop it; what will not fit later does.
    to_home(&[&past[..], &now].concat()).unwrap();
    let all = [&past[..], &now, &later].concat();
    assert_eq!(code(to_home(&all)), ErrorCode::BudgetExceedsParent);
}

#[test]
fn a_transaction_takes_one_of_its_kind() {
    let s = Fake::new();
    let fails = |id, kind| code(validate(&s, id, kind));
    validate(&s, "market", TransactionKind::Expense).unwrap();
    validate(&s, "salary", TransactionKind::Income).unwrap();
    let mismatch =
        ErrorCode::CategoryMismatch { category: "salary".into(), kind: TransactionKind::Expense };
    assert_eq!(fails("salary", TransactionKind::Expense), mismatch);
    assert_eq!(fails("market", TransactionKind::Transfer), ErrorCode::CategoryNotAllowed);
    assert_eq!(fails("nothing", TransactionKind::Expense), ErrorCode::CategoryNotFound);
}
