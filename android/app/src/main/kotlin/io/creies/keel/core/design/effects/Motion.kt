package io.creies.keel.core.design.effects

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import io.creies.keel.core.design.theme.Feel
import io.creies.keel.core.design.theme.Style
import io.creies.keel.core.design.theme.finish
import kotlin.math.roundToLong

/** Everything moves with these. Android turns them off by itself for whoever asks for no animations. */
val EaseOut = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
/** It goes a little too far and comes back. Only for what grows inside something: at an edge it would leave a gap. */
private val EaseLively = CubicBezierEasing(0.34f, 1.5f, 0.5f, 1f)
private const val QUICK = 120
private const val SCREEN = 260
private const val DRAW = 650

enum class Move { Beside, Deeper, Back, Up, Down }

/** Going in comes from the right, going back returns there, and a form rises from the bottom. Between tabs there is no direction. */
fun transitionOf(move: Move, finish: Style): ContentTransform {
    val quick = finish.time(QUICK)
    val screen = finish.time(SCREEN)
    val appear = fadeIn(tween(screen, easing = EaseOut))
    val vanish = fadeOut(tween(quick))
    return when (move) {
        Move.Beside -> fadeIn(tween(quick)) togetherWith fadeOut(tween(quick * 3 / 4))
        Move.Deeper -> slideInHorizontally(tween(screen, easing = EaseOut)) { it / 6 } + appear togetherWith slideOutHorizontally(tween(screen, easing = EaseOut)) { -it / 12 } + vanish
        Move.Back -> slideInHorizontally(tween(screen, easing = EaseOut)) { -it / 12 } + appear togetherWith slideOutHorizontally(tween(screen, easing = EaseOut)) { it / 6 } + vanish
        Move.Up -> slideInVertically(tween(screen, easing = EaseOut)) { it / 8 } + appear togetherWith vanish
        Move.Down -> appear togetherWith slideOutVertically(tween(screen, easing = EaseOut)) { it / 8 } + vanish
    }
}

/** From 0 to 1, once for each `key`: a chart is drawn when it is first seen, and not again when its data is refreshed. A `lively` one may go past 1 on its way. */
@Composable
fun rememberDrawing(key: String, lively: Boolean = false): () -> Float {
    val time = finish.time(DRAW)
    val easing = if (lively && finish.feel == Feel.Bouncy) EaseLively else EaseOut
    var drawn by rememberSaveable { mutableStateOf<String?>(null) }
    val progress = remember(key) { Animatable(if (drawn == key) 1f else 0f) }
    LaunchedEffect(key) {
        progress.animateTo(1f, tween(time, easing = easing))
        drawn = key
    }
    return progress::value
}

private class Roll(val from: Long, val to: Long)

/** A figure that goes from its last value to the new one. The first one appears as it is. */
@Composable
fun rolling(target: Long): Long {
    val time = finish.time(DRAW)
    var roll by remember { mutableStateOf(Roll(target, target)) }
    val progress = remember { Animatable(1f) }
    fun now() = if (progress.value >= 1f) roll.to else roll.from + ((roll.to - roll.from) * progress.value.toDouble()).roundToLong()
    LaunchedEffect(target) {
        if (roll.to == target && progress.value >= 1f) return@LaunchedEffect
        roll = Roll(now(), target)
        progress.snapTo(0f)
        progress.animateTo(1f, tween(time, easing = EaseOut))
    }
    return now()
}

/** It gives way under the finger and springs back, in the theme that is like that. What it does never waits for it. */
@Composable
fun Modifier.springy(source: InteractionSource): Modifier {
    val smooth = finish.feel == Feel.Smooth
    if (finish.feel != Feel.Bouncy && !smooth) return this
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (!pressed) 1f else if (smooth) 0.97f else 0.95f, spring(if (smooth) Spring.DampingRatioNoBouncy else Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Something is going on, without saying how much is left. */
@Composable
fun Modifier.breathing(): Modifier {
    val alpha by rememberInfiniteTransition(label = "breathing").animateFloat(1f, 0.4f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha")
    return graphicsLayer { this.alpha = alpha }
}
