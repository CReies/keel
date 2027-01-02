use crate::{Asked, Keel, disk::Folder};
use std::future::Future;
use std::pin::pin;
use std::task::{Context, Poll, Waker};

/// Nothing waits for anybody here: it ends the first time it is asked.
fn now<T>(f: impl Future<Output = T>) -> T {
    match pin!(f).poll(&mut Context::from_waker(Waker::noop())) {
        Poll::Ready(value) => value,
        Poll::Pending => panic!("it was left waiting"),
    }
}

fn open(at: &tempfile::TempDir) -> Keel<Folder> {
    now(Keel::start(Folder::new(at.path().join("keel")).unwrap())).unwrap()
}

fn ask(k: &Keel<Folder>, method: &str, path: &str, body: &str) -> (u16, String) {
    let (method, path, kind) =
        (method.into(), format!("/api{path}"), Some("application/json".into()));
    let a = now(k.answer(Asked { method, path, kind, body: body.into() })).unwrap();
    (a.status, String::from_utf8(a.body).unwrap())
}

fn add(k: &Keel<Folder>, name: &str) {
    let id = keel_application::ids::new();
    let account = format!(
        r#"{{"id":"{id}","name":"{name}","kind":"bank","currency":"COP","charges_gmf":false,"opening_balance":15000000,"opening_date":"2026-01-01"}}"#
    );
    let (status, said) = ask(k, "POST", "/accounts", &account);
    assert!(status < 300, "{status} {said}");
}

#[test]
fn what_is_written_is_there_after_opening_it_again() {
    let at = tempfile::tempdir().unwrap();
    add(&open(&at), "River Bank");
    let (status, said) = ask(&open(&at), "GET", "/accounts", "");
    assert_eq!(status, 200);
    assert!(said.contains("River Bank") && said.contains("15000000"), "{said}");
}

#[test]
fn a_copy_that_is_put_back_keeps_what_there_was() {
    let at = tempfile::tempdir().unwrap();
    let k = open(&at);
    add(&k, "River Bank");
    let copy = k.copy().unwrap();
    add(&k, "Later Bank");
    now(k.restore(copy)).unwrap();
    assert!(!ask(&k, "GET", "/accounts", "").1.contains("Later Bank"));
    now(k.restore(k.before().unwrap().unwrap())).unwrap();
    assert!(ask(&k, "GET", "/accounts", "").1.contains("Later Bank"));
    assert!(now(k.restore(b"not a copy".to_vec())).is_err());
    assert!(ask(&k, "GET", "/accounts", "").1.contains("Later Bank"));
}

#[test]
fn two_devices_end_up_with_the_same() {
    let (here, there) = (tempfile::tempdir().unwrap(), tempfile::tempdir().unwrap());
    let (a, b) = (open(&here), open(&there));
    add(&a, "River Bank");
    a.follow("first").unwrap();
    let copy = a.copy_to_share().unwrap();
    b.follow("second").unwrap();
    assert_eq!(now(b.join(Some(copy.clone()), vec![])).unwrap(), 0);
    add(&a, "From here");
    add(&b, "From there");
    let (from_a, from_b) = (a.wrote(0).unwrap(), b.wrote(0).unwrap());
    assert_eq!((from_a.len(), from_b.len()), (1, 1));
    now(a.join(Some(copy.clone()), from_b)).unwrap();
    now(b.join(Some(copy), from_a)).unwrap();
    let said = ask(&a, "GET", "/accounts", "").1;
    for name in ["River Bank", "From here", "From there"] {
        assert!(said.contains(name), "{said}");
    }
    assert_eq!(said, ask(&b, "GET", "/accounts", "").1);
}
