use super::*;
use jiff::civil::date;

#[test]
fn a_file_that_never_finishes_answering_is_cut_off() {
    let mut c = Connection::open_in_memory().unwrap();
    c.execute_batch(
        "CREATE VIEW endless AS WITH RECURSIVE n(x) AS (SELECT 1 UNION ALL SELECT x + 1 FROM n)
         SELECT count(*) FROM n",
    )
    .unwrap();
    distrust(&mut c, Duration::from_millis(50)).unwrap();
    let error = c.query_row("SELECT * FROM endless", [], |f| f.get::<_, i64>(0)).unwrap_err();
    assert_eq!(error.sqlite_error_code(), Some(rusqlite::ErrorCode::OperationInterrupted));
    assert!(!c.db_config(DbConfig::SQLITE_DBCONFIG_TRUSTED_SCHEMA).unwrap());
}

fn tx(id: &str, day: i8, amount: i64) -> Tx {
    Tx {
        id: id.into(),
        account: "a".into(),
        category: None,
        amount,
        payee: String::new(),
        note: String::new(),
        date: date(2027, 3, day),
        pair: None,
        cleared: false,
        initial: false,
        splits: vec![],
    }
}

fn statement(initial: i64, amounts: &[(i8, i64)], unexplained: i64) -> Statement {
    let rows: Vec<Row> = amounts
        .iter()
        .map(|(d, m)| Row {
            date: date(2027, 3, *d),
            description: "x".into(),
            amount: *m,
            nature: None,
        })
        .collect();
    Statement {
        product: Product::parse("wallet").unwrap(),
        from: date(2027, 3, 1),
        to: date(2027, 3, 31),
        final_balance: initial + rows.iter().map(|f| f.amount).sum::<i64>() + unexplained,
        rows,
        unexplained,
        card: None,
    }
}

fn ids(l: &[&Tx]) -> Vec<String> {
    l.iter().map(|t| t.id.clone()).collect()
}

#[test]
fn the_statement_rules_over_actual() {
    let e = [statement(0, &[(5, -10), (5, -10), (20, 70)], 0)];
    let t = [tx("a", 5, -10), tx("b", 6, -10), tx("c", 9, 33)];
    let c = crosscheck(&e, &t.iter().collect::<Vec<_>>());
    assert_eq!(c.pairs.len(), 2);
    assert_eq!(c.statement_only.iter().map(|f| f.amount).collect::<Vec<_>>(), [70]);
    assert_eq!(ids(&c.actual_only), ["c"]);
}

#[test]
fn keeps_what_explains_the_statement_balance() {
    let e = [statement(0, &[(5, -10)], -66)];
    let t = [tx("a", 5, -10), tx("b", 30, -66)];
    let c = crosscheck(&e, &t.iter().collect::<Vec<_>>());
    assert_eq!((ids(&c.by_balance), c.actual_only.len()), (vec!["b".to_owned()], 0));
    let t = [tx("a", 5, -10), tx("b", 30, -66), tx("c", 30, 4)];
    let c = crosscheck(&e, &t.iter().collect::<Vec<_>>());
    assert_eq!((ids(&c.by_balance), ids(&c.actual_only)), (vec!["b".into()], vec!["c".into()]));
}

#[test]
fn the_statement_opening_balance_is_not_counted_as_income() {
    let e = [statement(500, &[(5, -10)], 0)];
    let t = [tx("a", 1, 500), tx("b", 5, -10)];
    let c = crosscheck(&e, &t.iter().collect::<Vec<_>>());
    assert_eq!((ids(&c.openings), c.opening_balance), (vec!["a".to_owned()], 500));
    assert!(c.actual_only.is_empty());
}

#[test]
fn shortens_long_notes_without_losing_them() {
    assert_eq!(texts("", "Corta"), ("Corta".into(), String::new()));
    assert_eq!(texts("Store", "Corta"), ("Store".into(), "Corta".into()));
    let long = "palabra ".repeat(20);
    let (d, n) = texts("", &long);
    assert!(d.ends_with("palabra…") && d.chars().count() <= 80);
    assert_eq!(n, long.trim());
}
