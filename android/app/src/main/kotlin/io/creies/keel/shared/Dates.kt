package io.creies.keel.shared

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Dates travel as `YYYY-MM-DD` text, always of Colombia, whatever the phone says. */
private val ZONE = ZoneId.of("America/Bogota")
private val DAYS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
private val MONTHS = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio",
    "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)

fun today(): String = LocalDate.now(ZONE).toString()

fun addDays(date: String, days: Long): String = LocalDate.parse(date).plusDays(days).toString()

/** `Hoy`, `Ayer`, `lunes, 3 de marzo` or, in another year, `3 de marzo de 2026`. */
fun dayName(date: String, today: String = today()): String {
    if (date == today) return "Hoy"
    if (date == addDays(today, -1)) return "Ayer"
    val d = LocalDate.parse(date)
    val day = "${d.dayOfMonth} de ${MONTHS[d.monthValue - 1]}"
    return if (date.take(4) == today.take(4)) "${DAYS[d.dayOfWeek.value - 1]}, $day" else "$day de ${d.year}"
}

/** `3 mar 2026` */
fun shortDate(date: String): String {
    val d = LocalDate.parse(date)
    return "${d.dayOfMonth} ${MONTHS[d.monthValue - 1].take(3)} ${d.year}"
}

private fun local(seconds: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochSecond(seconds), ZONE)

/** Day in Colombia of an instant in seconds. */
fun dayOf(seconds: Long): String = local(seconds).toLocalDate().toString()

/** `3:05 p. m.` */
fun timeOf(seconds: Long): String {
    val t = local(seconds)
    val hour = if (t.hour % 12 == 0) 12 else t.hour % 12
    return "$hour:${t.minute.toString().padStart(2, '0')} ${if (t.hour < 12) "a. m." else "p. m."}"
}
