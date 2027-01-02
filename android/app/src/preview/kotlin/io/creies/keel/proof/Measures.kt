package io.creies.keel.proof

import io.creies.keel.core.local.Native
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlin.time.measureTime

private const val TRANSACTIONS = 300

private fun ask(method: String, path: String, body: String = ""): String {
    val a = Native.answer(method, "/api$path", "application/json".takeIf { body.isNotEmpty() }, body.toByteArray())
    val said = a.body.decodeToString()
    check(a.status < 300) { "$method $path: ${a.status} $said" }
    return said
}

/** Made-up finances in a folder of their own, and what each thing took. */
fun measureNative(folder: File): String {
    val opening = measureTime { Native.start(folder.path) }
    val account = UUID.randomUUID().toString()
    val today = LocalDate.now()
    ask("POST", "/accounts", """{"id":"$account","name":"Bank $account","kind":"bank","currency":"COP","charges_gmf":false,"opening_balance":15000000,"opening_date":"${today.minusYears(1)}"}""")
    val writing = measureTime {
        repeat(TRANSACTIONS) { i ->
            ask(
                "POST",
                "/transactions",
                """{"id":"${UUID.randomUUID()}","date":"${today.minusDays(i % 300L)}","kind":"expense","account_id":"$account","to_account_id":null,"amount":100000,"to_amount":null,"category_id":null,"description":"Coffee $i","note":"","tags":[],"charges_gmf":false}""",
            )
        }
    }
    val panel = measureTime { ask("GET", "/summary?from=${today.withDayOfMonth(1)}&to=$today") }
    val accounts: String
    val listing = measureTime { accounts = ask("GET", "/accounts") }
    check("Bank $account" in accounts) { accounts }
    return "Rust: abrir $opening\nescribir, cada uno ${writing / TRANSACTIONS}\npanel $panel\ncuentas $listing"
}
