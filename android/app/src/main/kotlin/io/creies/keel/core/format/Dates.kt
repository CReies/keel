package io.creies.keel.core.format

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Dates travel as `YYYY-MM-DD` text, always of where the person lives, whatever the phone says. A phone may not know a new zone. */
private fun zone(): ZoneId = runCatching { ZoneId.of(here.region.zone) }.getOrDefault(ZoneId.systemDefault())

private val DAYS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
private val MONTHS = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio",
    "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)

fun today(): String = LocalDate.now(zone()).toString()

fun addDays(date: String, days: Long): String = LocalDate.parse(date).plusDays(days).toString()

/** `Hoy`, `Ayer`, `lunes, 3 de marzo` or, in another year, `3 de marzo de 2026`. */
fun dayName(date: String, today: String = today()): String {
    if (date == today) return "Hoy"
    if (date == addDays(today, -1)) return "Ayer"
    val d = LocalDate.parse(date)
    val day = "${d.dayOfMonth} de ${MONTHS[d.monthValue - 1]}"
    return if (date.take(4) == today.take(4)) "${DAYS[d.dayOfWeek.value - 1]}, $day" else "$day de ${d.year}"
}

/** `3 de marzo` */
fun dayAndMonth(date: String): String = "${LocalDate.parse(date).dayOfMonth} de ${monthOnly(date)}"

/** `hoy`, `mañana`, `en 5 días`, `hace 2 días`. */
fun relativeDay(date: String, today: String = today()): String = when (val n = daysBetween(today, date)) {
    0 -> "hoy"
    1 -> "mañana"
    -1 -> "ayer"
    else -> if (n > 0) "en $n días" else "hace ${-n} días"
}

/** Until the next time it is that hour there, and the day it will be. */
fun untilHour(hour: Int): Pair<String, Long> {
    val now = ZonedDateTime.now(zone())
    // The day a zone changes its hour is not 24 hours long.
    val next = now.toLocalDate().atTime(hour, 0).atZone(now.zone).let { if (it > now) it else it.plusDays(1) }
    return next.toLocalDate().toString() to java.time.Duration.between(now, next).toMillis()
}

/** `3 mar 2026` */
fun shortDate(date: String): String {
    val d = LocalDate.parse(date)
    return "${d.dayOfMonth} ${MONTHS[d.monthValue - 1].take(3)} ${d.year}"
}

/** The first day of the month that is `n` months away. */
fun monthOffset(date: String, n: Long): String = LocalDate.parse(date).withDayOfMonth(1).plusMonths(n).toString()

fun daysBetween(from: String, to: String): Int = (LocalDate.parse(to).toEpochDay() - LocalDate.parse(from).toEpochDay()).toInt()

/** `diciembre` */
fun monthOnly(date: String): String = MONTHS[LocalDate.parse(date).monthValue - 1]

/** `diciembre de 2026` */
fun monthName(date: String): String = "${monthOnly(date)} de ${date.take(4)}"

/** `dic 26` */
fun shortMonth(date: String): String = "${monthOnly(date).take(3)} ${date.substring(2, 4)}"

private fun local(seconds: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochSecond(seconds), zone())

/** Day there of an instant in seconds. */
fun dayOf(seconds: Long): String = local(seconds).toLocalDate().toString()

/** `3:05 p. m.` */
fun timeOf(seconds: Long): String {
    val t = local(seconds)
    val hour = if (t.hour % 12 == 0) 12 else t.hour % 12
    return "$hour:${t.minute.toString().padStart(2, '0')} ${if (t.hour < 12) "a. m." else "p. m."}"
}
