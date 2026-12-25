package io.creies.keel.core.design.theme

import io.creies.keel.core.format.today
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

class Day(val season: Season, val scene: Scene)

/** Of the northern hemisphere. The web does the same in `calendar.ts`: both are checked against `themes/calendar.json`. */
fun seasonOf(date: String): Day {
    val d = LocalDate.parse(date)
    val season = when (d.monthValue) {
        12, 1, 2 -> Season.Winter
        in 3..5 -> Season.Spring
        in 6..8 -> Season.Summer
        else -> Season.Autumn
    }
    return Day(season, special(d) ?: Scene.valueOf(season.name))
}

private fun special(d: LocalDate): Scene? = when (d.monthValue) {
    1 -> Scene.Fireworks.takeIf { d.dayOfMonth == 1 }
    // The week, from Monday to Sunday, of the third Saturday.
    9 -> Scene.Love.takeIf { d.with(DayOfWeek.SATURDAY).let { it.monthValue == 9 && it.dayOfMonth in 15..21 } }
    10 -> Scene.Halloween.takeIf { d.dayOfMonth >= 25 }
    12 -> when (d.dayOfMonth) {
        7, 8 -> Scene.Candles
        in 9..25 -> Scene.Christmas
        31 -> Scene.Fireworks
        else -> null
    }
    else -> null
}

private val dressed = ConcurrentHashMap<Scene, Theme>()

/** The one that changes with the date is made once for each thing there is to see. */
fun Theme.on(date: String?): Theme {
    if (season == null) return this
    val day = seasonOf(date ?: today())
    return dressed.getOrPut(day.scene) {
        val colors = SEASONS.getValue(day.season)
        Theme(id, name, colors.light, colors.dark, style, SCENE_COLORS.getValue(day.scene), day.season)
    }
}

/** What there is to see with a theme, if it has it or the person wants it over all of them. */
fun sceneOf(theme: Theme, adorned: Boolean, date: String?): Scene? = if (theme.season != null || adorned) seasonOf(date ?: today()).scene else null
