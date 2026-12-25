package io.creies.keel.goals.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.charts.Ring
import io.creies.keel.core.design.charts.Tone
import io.creies.keel.core.design.charts.toneOf
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalKind
import io.creies.keel.goals.domain.progress

/** The color of each open goal, always the same while the list does not change. */
@Composable
fun colorOf(g: Goal, goals: List<Goal>): Color {
    val p = palette
    // Where there is a single accent, it is not for this: a gauge in red would be an alert.
    if (finish.chart.kind == ChartKind.Dots) return p.chart()
    return if (g.isDone) p.income else p.hues[goals.indexOfFirst { it.id == g.id }.coerceAtLeast(0) % p.hues.size]
}

@Composable
internal fun toneOf(g: Goal, goals: List<Goal>) = if (g.isDone) Tone(palette.income) else palette.toneOf(goals.indexOfFirst { it.id == g.id }.coerceAtLeast(0))

private fun pictureOf(g: Goal): ImageVector = if (g.kind == GoalKind.Emergency) Pictures.Shield else Pictures.Savings

/** How far along it is, around its drawing. */
@Composable
fun GoalRing(g: Goal, color: Color, modifier: Modifier = Modifier, size: Dp = 46.dp) =
    Ring(g.progress(), color, modifier, size) { Icon(if (g.isDone) Icons.Check else pictureOf(g), null, Modifier.size(size * 0.42f), color) }
