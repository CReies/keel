package io.creies.keel.schedules.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.chosenColor
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.isDark
import io.creies.keel.core.design.theme.onChosen
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.today
import io.creies.keel.schedules.domain.DayState
import io.creies.keel.schedules.domain.DayThings
import io.creies.keel.schedules.domain.dayLabel
import io.creies.keel.schedules.domain.inMonth
import io.creies.keel.schedules.domain.monthStep
import io.creies.keel.schedules.domain.weeksOf

private val DAYS = listOf("L", "M", "M", "J", "V", "S", "D")

/** Filled for what already happened and hollow for what is scheduled: the colour is not the only difference. */
@Composable
internal fun Mark(state: DayState, over: Color? = null) {
    val color = over ?: if (state == DayState.Due) palette.alert else palette.bar
    val drawn = when (state) {
        DayState.Recorded -> Modifier.background(color, CircleShape)
        DayState.Upcoming -> Modifier.border(1.5.dp, color, CircleShape)
        DayState.Due -> Modifier.border(1.5.dp, color, RectangleShape)
    }
    Box(Modifier.size(7.dp).then(drawn))
}

/**
 * The month in weeks, with a mark for each kind of thing a day has. Sliding it, up or sideways, goes to the month beside:
 * the finger on it does not move the page.
 */
@Composable
internal fun MonthGrid(month: String, days: Map<String, DayThings>, chosen: String, onMove: (Long) -> Unit, onDay: (String) -> Unit) {
    val weeks = remember(month) { weeksOf(month) }
    val move by rememberUpdatedState(onMove)
    Column(
        Modifier.fillMaxWidth().testTag("month-grid").padding(horizontal = 12.dp).pointerInput(Unit) {
            var dragged = Offset.Zero
            detectDragGestures(
                onDragStart = { dragged = Offset.Zero },
                onDragEnd = {
                    val step = monthStep(dragged.x, dragged.y, 56.dp.toPx())
                    if (step != 0L) move(step)
                },
            ) { change, by ->
                change.consume()
                dragged += by
            }
        },
    ) {
        Row(Modifier.clearAndSetSemantics {}) { DAYS.forEach { Box(Modifier.weight(1f).height(28.dp), Alignment.Center) { Muted(it) } } }
        weeks.forEach { week -> Row { week.forEach { date -> Day(date, days[date], !inMonth(date, month), date == chosen, onDay) } } }
    }
}

@Composable
private fun RowScope.Day(date: String, things: DayThings?, outside: Boolean, on: Boolean, onDay: (String) -> Unit) {
    val p = palette
    val isToday = date == today()
    // The days of the months beside are darker than the page, with quieter numbers. By night the track is lighter than the page.
    val shade = if (isDark) Color.Black.copy(alpha = 0.28f) else p.track
    val quiet = if (isDark) p.muted.copy(alpha = 0.8f) else p.muted
    val rest = if (outside) shade else if (things != null) p.sheet else Color.Transparent
    val back by animateColorAsState(if (on) chosenColor else rest, label = "day")
    val shape = finish.bubble
    val says = dayLabel(date, things)
    Column(
        Modifier.weight(1f).height(50.dp).padding(2.dp).clip(shape).background(back).then(if (isToday) Modifier.border(1.5.dp, p.accent, shape) else Modifier)
            .selectable(on, role = Role.Button) { onDay(date) }.semantics { contentDescription = says },
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Text("${date.takeLast(2).toInt()}", Modifier.clearAndSetSemantics {}, color = if (on) onChosen else if (outside) quiet else p.ink, fontWeight = if (isToday) Strong else null, maxLines = 1)
        Row(Modifier.height(8.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            things?.states?.forEach { Mark(it, over = onChosen.takeIf { on }) }
        }
    }
}
