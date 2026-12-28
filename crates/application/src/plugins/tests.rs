use super::official::{OfficialList, entries, offers};
use super::prices::{PluginKeyInput, save_key};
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
        let mut list = self.0.borrow_mut();
        let before = list.iter().position(|x| x.manifest.id == p.manifest.id);
        let key = before.and_then(|at| list.remove(at).key);
        list.push(Installed { manifest: p.manifest.clone(), source, key });
        Ok(())
    }

    fn save_plugin_key(&self, id: &str, sealed: Option<&str>) -> AppResult<()> {
        for p in self.0.borrow_mut().iter_mut().filter(|p| p.manifest.id == id) {
            p.key = sealed.map(str::to_owned);
        }
        Ok(())
    }

    fn delete_plugin(&self, id: &str) -> AppResult<bool> {
        let before = self.0.borrow().len();
        self.0.borrow_mut().retain(|p| p.manifest.id != id);
        Ok(self.0.borrow().len() < before)
    }
}

/// It hides nothing: it only shows with what purpose something was kept.
struct Safe;

impl Vault for Safe {
    fn seal(&self, purpose: &str, text: &str) -> AppResult<String> {
        Ok(format!("{purpose}|{text}"))
    }

    fn open(&self, purpose: &str, sealed: &str) -> AppResult<Option<String>> {
        Ok(sealed.strip_prefix(&format!("{purpose}|")).map(str::to_owned))
    }
}

/// One that asks for prices to these sites.
fn prices(version: &str, sites: &[&str]) -> Package {
    let manifest = json!({ "format": 2, "id": "prices", "kind": "investment", "name": "Prices",
        "version": version, "author": "Someone", "prices": { "sites": sites, "example": "DEMO",
            "key": { "label": "API key", "in": "query", "name": "token" } } });
    let manifest = serde_json::from_value(manifest).unwrap();
    Package { manifest, code: vec![], fingerprint: String::new() }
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
    install(&shelf, &package("one", "1.0.0", "wallet"), PluginSource::Official, &[], 0).unwrap();
    let taken = install(&shelf, &package("two", "1.0.0", "wallet"), PluginSource::File, &[], 0);
    let plugin = "one".to_owned();
    assert!(
        matches!(taken, Err(AppError::Conflict(ErrorCode::PluginProductTaken { plugin: p })) if p == plugin)
    );
    // The same one again is another version of it.
    let again = preview(&shelf, &package("one", "1.1.0", "wallet")).unwrap();
    assert_eq!(again.replaces.unwrap().to_string(), "1.0.0");
    install(&shelf, &package("one", "1.1.0", "wallet"), PluginSource::File, &[], 0).unwrap();
    assert_eq!(shelf.plugins().unwrap().len(), 1);
}

#[test]
fn says_when_what_was_imported_has_no_reader() {
    let shelf = Shelf::default();
    assert!(list(&shelf.plugins().unwrap(), &used(&["wallet"]), &Safe).unwrap().missing);
    assert!(!list(&shelf.plugins().unwrap(), &[], &Safe).unwrap().missing);
    install(&shelf, &package("one", "1.0.0", "wallet"), PluginSource::Official, &[], 0).unwrap();
    assert!(!list(&shelf.plugins().unwrap(), &used(&["wallet"]), &Safe).unwrap().missing);
    remove(&shelf, "one").unwrap();
    assert!(matches!(remove(&shelf, "one"), Err(AppError::NotFound(ErrorCode::PluginNotFound))));
}

#[test]
fn offers_what_is_new_and_what_was_used() {
    let shelf = Shelf::default();
    install(&shelf, &package("one", "1.9.0", "a"), PluginSource::Official, &[], 0).unwrap();
    install(&shelf, &package("mine", "1.0.0", "b"), PluginSource::File, &[], 0).unwrap();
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
    newer["format"] = json!(4);
    let mut other = listed("other", "1.0.0", "b");
    other["kind"] = json!("telescope");
    let mut outside = listed("outside", "1.0.0", "c");
    outside["file"] = json!("../../outside-1.0.0.keel");
    // Whoever has not found the companions would learn here that there are.
    let mut companion = listed("companion", "1.0.0", "e");
    let card = json!({ "frames": ["walk0", "walk1", "sit0", "sleep0"], "says": ["Hey"] });
    let fields = json!({ "format": 3, "kind": "companion", "products": [], "companion": card });
    companion.as_object_mut().unwrap().extend(fields.as_object().unwrap().clone());
    assert!(serde_json::from_value::<Manifest>(companion.clone()).unwrap().check().is_ok());
    let list = read(&[newer, other, outside, companion, listed("fine", "1.0.0", "d")]);
    assert_eq!(list.iter().map(|e| e.manifest.id.as_str()).collect::<Vec<_>>(), ["fine"]);
}

#[test]
fn a_site_is_seen_before_asking_it_anything() {
    let shelf = Shelf::default();
    let (one, two) = ("one.example.com".to_owned(), "two.example.com".to_owned());
    let install = |package: &Package, accepted: &[String]| {
        install(&shelf, package, PluginSource::File, accepted, 0)
    };
    let refused = |r: AppResult<()>| match r {
        Err(AppError::Conflict(ErrorCode::PluginNewSites { sites })) => sites,
        other => panic!("{other:?}"),
    };
    let first = prices("1.0.0", &[&one]);
    assert_eq!(refused(install(&first, &[])), std::slice::from_ref(&one));
    assert_eq!(preview(&shelf, &first).unwrap().new_sites, std::slice::from_ref(&one));
    install(&first, std::slice::from_ref(&one)).unwrap();
    // The same sites are not asked about again.
    install(&prices("1.1.0", &[&one]), &[]).unwrap();

    let key = PluginKeyInput { key: " made-up ".into() };
    save_key(&shelf, &Safe, "prices", &key).unwrap();
    let state = || {
        let found = find(&shelf, "prices", &Safe).unwrap().prices.unwrap();
        (found.sites, found.key.unwrap().state)
    };
    assert_eq!(state(), (vec![one.clone()], KeyState::Saved));
    install(&prices("1.2.0", &[&one]), &[]).unwrap();
    assert_eq!(state().1, KeyState::Saved);

    // Another site is another decision, and the key was not for it.
    let more = prices("2.0.0", &[&one, &two]);
    assert_eq!(refused(install(&more, &[])), std::slice::from_ref(&two));
    install(&more, std::slice::from_ref(&two)).unwrap();
    assert_eq!(state(), (vec![one, two], KeyState::Missing));
}

#[test]
fn a_key_is_only_for_who_asks_for_one() {
    let shelf = Shelf::default();
    install(&shelf, &package("one", "1.0.0", "wallet"), PluginSource::File, &[], 0).unwrap();
    let save =
        |id: &str, key: &str| save_key(&shelf, &Safe, id, &PluginKeyInput { key: key.into() });
    assert!(matches!(save("one", "x"), Err(AppError::Invalid(ErrorCode::InvalidData))));
    assert!(matches!(save("two", "x"), Err(AppError::NotFound(ErrorCode::PluginNotFound))));
    let sites = ["one.example.com".to_owned()];
    install(&shelf, &prices("1.0.0", &["one.example.com"]), PluginSource::File, &sites, 0).unwrap();
    assert!(save("prices", "two\r\nlines").is_err());
    assert_eq!(save("prices", "x").unwrap(), KeyState::Saved);
    assert_eq!(save("prices", " ").unwrap(), KeyState::Missing);
}
