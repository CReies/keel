;; The bank of the tests. Its statements already say in JSON what a reader has to answer: it only
;; looks for where it starts. `plugin.wasm` is this same file, compiled.
(module
  (memory (export "memory") 2)
  (data (i32.const 16) "null")

  (func (export "keel_alloc") (param $length i32) (result i32)
    (drop (memory.grow (i32.shr_u (local.get $length) (i32.const 16))))
    (i32.const 1024))

  (func (export "keel_read_statement") (param $at i32) (param $length i32) (result i64)
    (local $end i32)
    (local.set $end (i32.add (local.get $at) (local.get $length)))
    (loop $next
      (if (i32.ge_u (local.get $at) (local.get $end))
        (then (return (i64.or (i64.shl (i64.const 16) (i64.const 32)) (i64.const 4)))))
      (if (i32.ne (i32.load8_u (local.get $at)) (i32.const 123))
        (then
          (local.set $at (i32.add (local.get $at) (i32.const 1)))
          (br $next))))
    (i64.or
      (i64.shl (i64.extend_i32_u (local.get $at)) (i64.const 32))
      (i64.extend_i32_u (i32.sub (local.get $end) (local.get $at))))))
