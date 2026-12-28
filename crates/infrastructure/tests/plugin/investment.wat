;; The platform and the prices of the tests. Its statements already say in JSON what a reader has to
;; answer, and so does its site. `investment.wasm` is this same file, compiled.
(module
  (memory (export "memory") 2)
  (data (i32.const 16) "null")
  (data (i32.const 32) "{\"url\":\"https://prices.example.com/quote/")
  (data (i32.const 96) "?from=")

  (func (export "keel_alloc") (param $length i32) (result i32)
    (drop (memory.grow (i32.shr_u (local.get $length) (i32.const 16))))
    (i32.const 1024))

  (func $place (param $at i32) (param $end i32) (result i64)
    (i64.or
      (i64.shl (i64.extend_i32_u (local.get $at)) (i64.const 32))
      (i64.extend_i32_u (i32.sub (local.get $end) (local.get $at)))))

  ;; What there is after the first byte like that one, that one included or not. `null` without any.
  (func $from (param $at i32) (param $length i32) (param $byte i32) (param $skip i32) (result i64)
    (local $end i32)
    (local.set $end (i32.add (local.get $at) (local.get $length)))
    (loop $next
      (if (i32.ge_u (local.get $at) (local.get $end))
        (then (return (call $place (i32.const 16) (i32.const 20)))))
      (if (i32.ne (i32.load8_u (local.get $at)) (local.get $byte))
        (then
          (local.set $at (i32.add (local.get $at) (i32.const 1)))
          (br $next))))
    (call $place (i32.add (local.get $at) (local.get $skip)) (local.get $end)))

  (func (export "keel_read_investments") (param $at i32) (param $length i32) (result i64)
    (call $from (local.get $at) (local.get $length) (i32.const 123) (i32.const 0)))

  ;; The question goes in the first line, and what the site answered after it.
  (func (export "keel_read_prices") (param $at i32) (param $length i32) (result i64)
    (call $from (local.get $at) (local.get $length) (i32.const 10) (i32.const 1)))

  ;; {"code":"DEMO","from":"2027-01-01",… becomes …/quote/DEMO?from=2027-01-01
  (func (export "keel_price_request") (param $at i32) (param $length i32) (result i64)
    (local $out i32)
    (local $end i32)
    (local.set $at (i32.add (local.get $at) (i32.const 9)))
    ;; A code that begins with "0" is one it does not understand.
    (if (i32.eq (i32.load8_u (local.get $at)) (i32.const 48))
      (then (return (call $place (i32.const 16) (i32.const 20)))))
    (memory.copy (i32.const 512) (i32.const 32) (i32.const 41))
    (local.set $out (i32.const 553))
    (loop $code
      (if (i32.ne (i32.load8_u (local.get $at)) (i32.const 34))
        (then
          (i32.store8 (local.get $out) (i32.load8_u (local.get $at)))
          (local.set $out (i32.add (local.get $out) (i32.const 1)))
          (local.set $at (i32.add (local.get $at) (i32.const 1)))
          (br $code))))
    (memory.copy (local.get $out) (i32.const 96) (i32.const 6))
    (memory.copy (i32.add (local.get $out) (i32.const 6)) (i32.add (local.get $at) (i32.const 10)) (i32.const 10))
    (local.set $end (i32.add (local.get $out) (i32.const 18)))
    (i32.store8 (i32.sub (local.get $end) (i32.const 2)) (i32.const 34))
    (i32.store8 (i32.sub (local.get $end) (i32.const 1)) (i32.const 125))
    (call $place (i32.const 512) (local.get $end))))
