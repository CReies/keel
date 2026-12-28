use super::*;

/// A module with what every plugin has, and what the reading does.
fn module(extra: &str, reading: &str) -> Vec<u8> {
    let text = format!(
        r#"(module {extra}
            (memory (export "memory") 1)
            (func (export "keel_alloc") (param i32) (result i32) (i32.const 0))
            (func (export "keel_read_statement") (param i32 i32) (result i64) {reading}))"#
    );
    wat::parse_str(text).unwrap()
}

fn read(reading: &str) -> Result<Vec<u8>, String> {
    Sandbox::open(&module("", reading), &[READ_STATEMENT])
        .unwrap()
        .read_statement(&["a\nb".into(), "c".into()])
}

#[test]
fn receives_a_row_per_line_and_answers_a_text() {
    // The same it was given: from the start of the memory, with its length.
    let same = "(i64.extend_i32_u (local.get 1))";
    assert_eq!(read(same).unwrap(), b"a b\nc");
}

#[test]
fn asks_for_nothing_from_outside() {
    for import in [
        r#"(import "env" "now" (func (result i64)))"#,
        r#"(import "wasi_snapshot_preview1" "fd_write" (func (param i32 i32 i32 i32) (result i32)))"#,
    ] {
        let opened = Sandbox::open(&module(import, "(i64.const 0)"), &[]);
        assert!(matches!(opened.err(), Some(Refused::AsksFor(_))), "{import}");
    }
}

#[test]
fn an_incomplete_one_does_not_open() {
    let refused = |text: &str| Sandbox::open(&wat::parse_str(text).unwrap(), &[]).err();
    assert_eq!(refused("(module)"), Some(Refused::Missing("memory")));
    let only = r#"(module (memory (export "memory") 1))"#;
    assert_eq!(refused(only), Some(Refused::Missing("keel_alloc")));
    // More memory than it can have, already at the start.
    assert!(refused(r#"(module (memory (export "memory") 2000))"#).is_some());
    let start = r#"(module (func $f (loop (br 0))) (start $f))"#;
    assert!(matches!(refused(start), Some(Refused::Invalid(_))));
}

#[test]
fn it_has_to_know_what_its_card_says() {
    let opened = |needs: &[&'static str]| Sandbox::open(&module("", "(i64.const 0)"), needs).err();
    assert_eq!(opened(&[READ_STATEMENT]), None);
    let both = [READ_STATEMENT, PRICE_REQUEST];
    assert_eq!(opened(&both), Some(Refused::Missing(PRICE_REQUEST)));
}

#[test]
fn one_that_never_ends_is_cut_off() {
    assert!(read("(loop (br 0)) (i64.const 0)").unwrap_err().contains("fuel"));
}

#[test]
fn one_that_wants_all_the_memory_is_cut_off() {
    let more = "(loop (drop (memory.grow (i32.const 100))) (br 0)) (i64.const 0)";
    assert!(read(more).is_err());
}

#[test]
fn one_that_calls_itself_forever_is_cut_off() {
    let again = r#"(func $f (call $f))"#;
    let code = module(again, "(call $f) (i64.const 0)");
    assert!(Sandbox::open(&code, &[]).unwrap().read_statement(&[]).is_err());
}

#[test]
fn an_answer_from_outside_its_memory_is_not_read() {
    for answer in [
        "(i64.const -1)",
        "(i64.const 70000)",
        "(i64.shl (i64.const 65535) (i64.const 32)) (i64.const 2) (i64.or)",
    ] {
        assert!(read(answer).is_err(), "{answer}");
    }
}
