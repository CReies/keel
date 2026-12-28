use super::official::{OfficialList, entries, offers};
use super::*;
use serde_json::{Value, json};
use std::cell::RefCell;

fn card(id: &str, version: &str, product: &str) -> Value {
    json!({ "format": 1, "id": id, "kind": "bank", "name": id, "version": version,
        "author": "Someone", "products": [{ "code": product, "name": product, "kind": "bank",
            "currency": "COP" }] })
}

fn package(id: &str, version: &str, product: &str) -> Package {
    let manifest = serde_json::from_value(card(id, version, product)).unwrap();
    Package { manifest, code: vec![], fingerprint: String::new() }
}

#[derive(Default)]
struct Shelf(RefCell<Vec<Installed>>);

impl PluginReads for Shelf {
    fn plugins(&self) -> AppResult<Vec<Installed>> {
        Ok(self.0.borrow().clone())
    }
}

impl PluginWrites for Shelf {
    fn save_plugin(&self, p: &Package, source: PluginSource, _: i64) -> AppResult<()> {
        self.delete_plugin(&p.manifest.id)?;
        self.0.borrow_mut().push(Installed { manifest: p.manifest.clone(), source });
        Ok(())
    }

    fn delete_plugin(&self, id: &str) -> AppResult<bool> {
        let before = self.0.borrow().len();
        self.0.borrow_mut().retain(|p| p.manifest.id != id);
        Ok(self.0.borrow().len() < before)
    }
}

fn used(codes: &[&str]) -> Vec<Product> {
    codes.iter().map(|c| Product::parse(c).unwrap()).collect()
}

fn listed(id: &str, version: &str, product: &str) -> Value {
    let mut v = card(id, version, product);
    v["file"] = json!(format!("{id}-{version}.keel"));
    v["sha256"] = json!("00");
    v
}

fn read(plugins: &[Value]) -> Vec<official::Entry> {
    entries(serde_json::from_value::<OfficialList>(json!({ "plugins": plugins })).unwrap())
}

#[test]
fn a_product_is_of_a_single_plugin() {
    let shelf = Shelf::default();
    install(&shelf, &package("one", "1.0.0", "wallet"), PluginSource::Official, 0).unwrap();
    let taken = install(&shelf, &package("two", "1.0.0", "wallet"), PluginSource::File, 0);
    let plugin = "one".to_owned();
    assert!(
        matches!(taken, Err(AppError::Conflict(ErrorCode::PluginProductTaken { plugin: p })) if p == plugin)
    );
    // The same one again is another version of it.
    let again = preview(&shelf, &package("one", "1.1.0", "wallet")).unwrap();
    assert_eq!(again.replaces.unwrap().to_string(), "1.0.0");
    install(&shelf, &package("one", "1.1.0", "wallet"), PluginSource::File, 0).unwrap();
    assert_eq!(shelf.plugins().unwrap().len(), 1);
}

#[test]
fn says_when_what_was_imported_has_no_reader() {
    let shelf = Shelf::default();
    assert!(list(&shelf.plugins().unwrap(), &used(&["wallet"])).missing);
    assert!(!list(&shelf.plugins().unwrap(), &[]).missing);
    install(&shelf, &package("one", "1.0.0", "wallet"), PluginSource::Official, 0).unwrap();
    assert!(!list(&shelf.plugins().unwrap(), &used(&["wallet"])).missing);
    remove(&shelf, "one").unwrap();
    assert!(matches!(remove(&shelf, "one"), Err(AppError::NotFound(ErrorCode::PluginNotFound))));
}

#[test]
fn offers_what_is_new_and_what_was_used() {
    let shelf = Shelf::default();
    install(&shelf, &package("one", "1.9.0", "a"), PluginSource::Official, 0).unwrap();
    install(&shelf, &package("mine", "1.0.0", "b"), PluginSource::File, 0).unwrap();
    let list = read(&[
        listed("two", "1.0.0", "c"),
        listed("one", "1.10.0", "a"),
        listed("mine", "2.0.0", "b"),
    ]);
    let offers = offers(&list, &shelf.plugins().unwrap(), &used(&["a", "c"]));
    let seen: Vec<_> = offers.iter().map(|o| (o.id.as_str(), o.update, o.used)).collect();
    assert_eq!(seen, [("mine", false, false), ("one", true, false), ("two", false, true)]);
}

#[test]
fn an_entry_it_does_not_understand_does_not_hide_the_others() {
    let mut newer = listed("newer", "1.0.0", "a");
    newer["format"] = json!(2);
    let mut other = listed("other", "1.0.0", "b");
    other["kind"] = json!("telescope");
    let mut outside = listed("outside", "1.0.0", "c");
    outside["file"] = json!("../../outside-1.0.0.keel");
    let list = read(&[newer, other, outside, listed("fine", "1.0.0", "d")]);
    assert_eq!(list.iter().map(|e| e.manifest.id.as_str()).collect::<Vec<_>>(), ["fine"]);
}
