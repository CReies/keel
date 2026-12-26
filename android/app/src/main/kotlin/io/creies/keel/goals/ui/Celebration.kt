package io.creies.keel.goals.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.effects.rememberStill
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.session.Session
import kotlin.random.Random

/** Follow the plans across screens, including deposits made outside the goal page. */
@Composable
fun Celebration(session: Session) {
    val goals by session.goals.all.collectAsState()
    val loans by session.loans.all.collectAsState()
    val still = rememberStill()
    val duration = finish.time(1500)
    val progress = remember(session) { Animatable(1f) }
    var saving by remember(session) { mutableStateOf(emptySet<String>()) }
    var owing by remember(session) { mutableStateOf(emptySet<String>()) }
    var burst by remember(session) { mutableIntStateOf(0) }

    LaunchedEffect(session, goals, loans, still) {
        val reached = goals?.goals.orEmpty().any { it.isDone && it.id in saving }
        val paid = loans.orEmpty().any { it.owed <= 0 && it.id in owing }
        saving = goals?.goals.orEmpty().filterNot { it.isDone }.mapTo(HashSet()) { it.id }
        owing = loans.orEmpty().filter { it.owed > 0 }.mapTo(HashSet()) { it.id }
        if (still) burst = 0
        else if (reached || paid) burst++
    }
    LaunchedEffect(session, burst) {
        if (burst > 0) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(duration, easing = LinearEasing))
            burst = 0
        }
    }

    if (still || burst == 0) return
    val p = palette
    val colors = listOf(p.accent, p.income, p.spend, p.hues[4])
    val pieces = remember { List(48) { Offset(0.1f + Random.nextFloat() * 0.45f, 0.18f + Random.nextFloat() * 0.32f) } }
    Canvas(Modifier.fillMaxSize()) {
        val t = progress.value
        val paper = Size(7.dp.toPx(), 11.dp.toPx())
        pieces.forEachIndexed { i, travel ->
            val x = 0.04f + travel.x * t
            val y = 0.58f - travel.y * 4f * t * (1f - t) + 0.35f * t * t
            val at = Offset(size.width * (if (i % 2 == 0) x else 1f - x), size.height * y)
            rotate(720f * t, at) {
                drawRect(colors[i % colors.size], at, paper, alpha = (1f - t).coerceIn(0f, 1f))
            }
        }
    }
}
