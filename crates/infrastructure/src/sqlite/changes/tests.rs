use super::*;
use crate::sqlite::db::blank;

fn change(id: &str, at: i64) -> Change {
    Change {
        id: id.into(),
        at,
        method: "PUT".into(),
        path: "/api/look".into(),
        kind: Some("application/json".into()),
        body: b"{}".to_vec(),
    }
}

/// Writes something because of a change, as a request does.
fn write(c: &mut Connection, change: &Change, sql: &str, is_refused: bool) {
    doing(Some(change.clone()));
    let tx = c.transaction().unwrap();
    let before = tx.total_changes();
    tx.execute_batch(sql).unwrap();
    note(&tx, before).unwrap();
    if is_refused {
        tx.rollback().unwrap();
    } else {
        tx.commit().unwrap();
    }
    doing(None);
}

const SOMETHING: &str = "INSERT INTO settings (key, value) VALUES ('made up', '1')
                         ON CONFLICT (key) DO UPDATE SET value = value || '1'";

#[test]
fn notes_what_was_written_and_nothing_else() {
    let mut c = blank().unwrap();
    write(&mut c, &change("alone", 1), SOMETHING, false);
    assert_eq!(noted(&c).unwrap(), []);

    follow(&c, "phone").unwrap();
    assert_eq!(device(&c).unwrap().as_deref(), Some("phone"));
    write(&mut c, &change("kept", 10), SOMETHING, false);
    write(&mut c, &change("refused", 20), SOMETHING, true);
    let nothing = "UPDATE settings SET value = '2' WHERE key = 'nobody'";
    write(&mut c, &change("nothing", 30), nothing, false);
    // Without a change there is nothing to do again.
    c.execute_batch(SOMETHING).unwrap();
    let all = noted(&c).unwrap();
    assert_eq!(all.iter().map(|n| &n.change).collect::<Vec<_>>(), [&change("kept", 10)]);
}

#[test]
fn their_order_does_not_go_back_with_the_clock() {
    let mut c = blank().unwrap();
    follow(&c, "phone").unwrap();
    for (id, at) in [("a", 1000), ("b", 400), ("c", 1001), ("d", 5000)] {
        write(&mut c, &change(id, at), SOMETHING, false);
    }
    let all = noted(&c).unwrap();
    assert_eq!(all.iter().map(|n| n.turn).collect::<Vec<_>>(), [1000, 1001, 1002, 5000]);
    assert_eq!(all.iter().map(|n| n.change.at).collect::<Vec<_>>(), [1000, 400, 1001, 5000]);
}

#[test]
fn a_change_that_writes_twice_is_one() {
    let mut c = blank().unwrap();
    follow(&c, "phone").unwrap();
    write(&mut c, &change("a", 1), SOMETHING, false);
    write(&mut c, &change("a", 1), SOMETHING, false);
    assert_eq!(noted(&c).unwrap().len(), 1);
}

#[test]
fn an_automatic_one_is_the_same_everywhere() {
    let phone = Change::automatic("rent", "2026-12-01", 1);
    assert_eq!(phone.id, Change::automatic("rent", "2026-12-01", 2).id);
    assert_ne!(phone.id, Change::automatic("rent", "2027-01-01", 1).id);
}

#[test]
fn a_copy_in_another_place_does_not_go_on_with_the_name() {
    let mut c = blank().unwrap();
    leave_nameless(&c).unwrap();
    follow(&c, "phone").unwrap();
    write(&mut c, &change("a", 1000), SOMETHING, false);
    leave_nameless(&c).unwrap();
    assert_eq!(device(&c).unwrap(), None);
    write(&mut c, &change("b", 1001), SOMETHING, false);
    assert_eq!(noted(&c).unwrap(), []);

    // With its own name it only has what it writes from then on, after what the copy brought.
    follow(&c, "laptop").unwrap();
    write(&mut c, &change("c", 5), SOMETHING, false);
    let all = noted(&c).unwrap();
    assert_eq!(all.iter().map(|n| (&*n.change.id, n.turn)).collect::<Vec<_>>(), [("c", 1001)]);
}
