use super::server::migrate_files;
use super::*;
use std::time::Duration;

#[test]
fn migrates_once_and_copies_before_updating() {
    let dir = tempfile::tempdir().unwrap();
    let mut c = Connection::open(dir.path().join("x.db")).unwrap();
    let v1 = "CREATE TABLE a (n INTEGER); INSERT INTO a VALUES (7);";
    migrate_files(&mut c, dir.path(), 1, &[v1]).unwrap();
    migrate_files(&mut c, dir.path(), 1, &[v1]).unwrap();
    assert!(!dir.path().join("before-migrate-v1-1.db").exists());

    migrate_files(&mut c, dir.path(), 2, &[v1, "ALTER TABLE a ADD COLUMN m INTEGER;"]).unwrap();
    assert!(c.prepare("SELECT m FROM a").is_ok());
    let copy = Connection::open(dir.path().join("before-migrate-v1-2.db")).unwrap();
    assert!(copy.prepare("SELECT m FROM a").is_err());
    let n: i64 = copy.query_row("SELECT n FROM a", [], |f| f.get(0)).unwrap();
    assert_eq!(n, 7);
}

#[tokio::test]
async fn a_read_sees_a_single_moment() {
    let dir = tempfile::tempdir().unwrap();
    let db = Db::open(dir.path(), dir.path(), 1).unwrap();
    let other = Connection::open(dir.path().join(FILE)).unwrap();
    let count = |c: &Connection| -> i64 {
        c.query_row("SELECT count(*) FROM settings", [], |f| f.get(0)).unwrap()
    };
    let (before, after) = db
        .read(move |c| {
            let before = count(c);
            other.execute("INSERT INTO settings VALUES ('made up', '1')", [])?;
            Ok((before, count(c)))
        })
        .await
        .unwrap();
    assert_eq!(before, after);
    assert_eq!(db.read(move |c| Ok(count(c))).await.unwrap(), before + 1);
}

#[tokio::test]
async fn a_slow_read_does_not_hold_up_the_next() {
    let dir = tempfile::tempdir().unwrap();
    let db = Db::open(dir.path(), dir.path(), 1).unwrap();
    let (started, running) = tokio::sync::oneshot::channel();
    let (answered, waiting) = std::sync::mpsc::channel();
    let slow = db.read(move |_| {
        let _ = started.send(());
        Ok(waiting.recv_timeout(Duration::from_secs(5)).is_ok())
    });
    // Only once the slow one holds its reader.
    let quick = async {
        running.await.unwrap();
        db.read(move |_| Ok(answered.send(()).is_ok())).await
    };
    let (in_time, _) = tokio::join!(slow, quick);
    assert!(in_time.unwrap());
}

#[test]
fn a_failed_migration_leaves_no_changes() {
    let dir = tempfile::tempdir().unwrap();
    let mut c = Connection::open_in_memory().unwrap();
    assert!(migrate_files(&mut c, dir.path(), 1, &["CREATE TABLE a (n); BROKEN;"]).is_err());
    let n: i64 = c.query_row("SELECT count(*) FROM sqlite_master", [], |f| f.get(0)).unwrap();
    assert_eq!(n, 0);
}

/// Every row of a table, to see that none changed.
fn rows(c: &Connection, table: &str, columns: &str) -> Vec<String> {
    let sql = format!("SELECT json_array({columns}) FROM {table} ORDER BY 1");
    let mut s = c.prepare(&sql).unwrap();
    s.query_map([], |f| f.get(0)).unwrap().collect::<Result<_, _>>().unwrap()
}

#[test]
fn a_keel_of_three_currencies_opens_with_all_its_rows() {
    let dir = tempfile::tempdir().unwrap();
    let mut c = Connection::open(dir.path().join(FILE)).unwrap();
    prepare(&c).unwrap();
    migrate_files(&mut c, dir.path(), 1, &MIGRATIONS[..12]).unwrap();
    c.execute_batch(
        "INSERT INTO accounts (id, name, kind, currency, charges_gmf, position, role) VALUES
           ('a', 'Bank', 'bank', 'COP', 1, 1, 'available'),
           ('b', 'Broker', 'platform', 'USD', 0, 2, 'investment');
         INSERT INTO transactions (id, date, kind, request_fingerprint, created_at, updated_at)
           VALUES ('t', '2026-01-02', 'expense', 'f', 1, 1);
         INSERT INTO entries (transaction_id, account_id, amount, role, category_id) VALUES
           ('t', 'a', -100000, 'main', 'mercado'), ('t', 'a', -400, 'gmf', 'gmf');
         INSERT INTO closings VALUES ('a', '2026-01-31', -100400, 1);
         INSERT INTO goals (id, name, kind, currency, target, created_at)
           VALUES ('g', 'Trip', 'saving', 'EUR', 5000, 1);
         INSERT INTO goal_shares VALUES ('g', 'a', 1000, NULL);
         INSERT INTO goal_milestones VALUES ('g', 2500);
         INSERT INTO budgets VALUES ('mercado', 'COP', '2026-01-01', 900000);
         INSERT INTO exchange_rates VALUES ('USD', '2026-01-02', '4000.5', 'official'),
           ('EUR', '2026-01-02', '4500', 'manual');
         INSERT INTO assets (id, account_id, name, kind, created_at)
           VALUES ('x', 'b', 'Made up', 'stock', 1);
         INSERT INTO operations (id, asset_id, date, kind, units, amount, fee, fx, created_at)
           VALUES ('o', 'x', '2026-01-02', 'buy', '1', 100, 0, '4000.5', 1);",
    )
    .unwrap();
    let kept = [
        ("accounts", "id, name, kind, currency, charges_gmf, position, archived, version, role"),
        ("entries", "id, transaction_id, account_id, amount, role, category_id"),
        ("closings", "account_id, date, balance"),
        ("goals", "id, name, kind, currency, target, months, closed_on, version"),
        ("goal_shares", "goal_id, account_id, amount"),
        ("goal_milestones", "goal_id, value"),
        ("budgets", "category_id, currency, month, amount"),
        ("operations", "id, asset_id, units, amount, fx"),
    ];
    let read = |c: &Connection| kept.map(|(table, columns)| rows(c, table, columns));
    let before = read(&c);
    drop(c);

    drop(Db::open(dir.path(), dir.path(), 2).unwrap());
    // Opened again, as when the machine restarts: the rules are read from the file.
    let c = Connection::open(dir.path().join(FILE)).unwrap();
    prepare(&c).unwrap();
    assert_eq!(read(&c), before);
    assert_eq!(check(&c).unwrap(), MIGRATIONS.len());
    assert!(!c.prepare("PRAGMA foreign_key_check").unwrap().exists([]).unwrap());
    let whole: String = c.query_row("PRAGMA integrity_check", [], |f| f.get(0)).unwrap();
    assert_eq!(whole, "ok");
    assert_eq!(
        rows(&c, "currency_rates", "main, currency, date, rate, source"),
        [
            r#"["COP","EUR","2026-01-02","4500","manual"]"#,
            r#"["COP","USD","2026-01-02","4000.5","official"]"#
        ]
    );
    assert_eq!(rows(&c, "operations", "fx_main"), [r#"["COP"]"#]);
    let region: String =
        c.query_row("SELECT value FROM settings WHERE key = 'region'", [], |f| f.get(0)).unwrap();
    let region: keel_application::region::Region = serde_json::from_str(&region).unwrap();
    assert_eq!(region, keel_application::region::Region::default());

    // Any currency goes in, and what is not one still does not.
    c.execute_batch(
        "INSERT INTO accounts (id, name, kind, currency) VALUES ('c', 'Chile', 'cash', 'CLP');
         INSERT INTO goals (id, name, kind, currency, target, created_at)
           VALUES ('h', 'House', 'saving', 'MXN', 1, 1);
         INSERT INTO budgets VALUES ('mercado', 'PEN', '2026-01-01', 1);",
    )
    .unwrap();
    for bad in ["cop", "", "PESO"] {
        let sql = "INSERT INTO accounts (id, name, kind, currency) VALUES (?1, ?1, 'cash', ?1)";
        assert!(c.execute(sql, [bad]).is_err(), "{bad}");
    }
    // The accounts still take what is theirs with them.
    assert!(c.execute("INSERT INTO closings VALUES ('nobody', '2026-01-31', 1, 1)", []).is_err());
    let copy = Connection::open(dir.path().join("before-migrate-v12-2.db")).unwrap();
    assert_eq!(read(&copy), before);
}

#[test]
fn a_new_one_has_not_said_where_it_is() {
    let c = blank().unwrap();
    assert!(rows(&c, "settings", "key").iter().all(|k| k != r#"["region"]"#));
}

#[test]
fn does_not_open_a_newer_database() {
    let dir = tempfile::tempdir().unwrap();
    let mut c = Connection::open_in_memory().unwrap();
    c.pragma_update(None, "user_version", 999).unwrap();
    assert!(matches!(
        migrate_files(&mut c, dir.path(), 1, MIGRATIONS),
        Err(DbError::FutureVersion { found: 999, .. })
    ));
}
