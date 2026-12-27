package io.creies.keel.importing.domain

fun readingFor(d: ParsedCsv, account: String): Reading =
    Reading(account, null, d.rows, listOfNotNull(d.finalBalance?.let { Cutoff(d.rows.maxOf { r -> r.date }, it) }))
