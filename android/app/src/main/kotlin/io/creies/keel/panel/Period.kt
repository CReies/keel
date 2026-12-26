package io.creies.keel.panel

import io.creies.keel.api.DateRange
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.monthOnly
import io.creies.keel.core.format.today
import kotlinx.serialization.Serializable

/** A whole month or a whole year, from its first day. */
@Serializable
data class Period(val from: String, val isYear: Boolean = false) {
    private val length get() = if (isYear) 12L else 1L
    val to: String get() = addDays(monthOffset(from, length), -1)

    fun step(n: Int) = copy(from = monthOffset(from, n * length))

    /** `diciembre`, `diciembre de 2025` or `2026`. */
    fun title(today: String = today()): String = when {
        isYear -> from.take(4)
        from.take(4) == today.take(4) -> monthOnly(from)
        else -> monthName(from)
    }

    /** The other side of the comparison. */
    fun pair(previous: DateRange): String = if (isYear) previous.from.take(4) else monthOnly(previous.from)

    companion object {
        fun monthOf(day: String = today()) = Period(monthOffset(day, 0))
        fun yearOf(day: String = today()) = Period("${day.take(4)}-01-01", isYear = true)
    }
}
