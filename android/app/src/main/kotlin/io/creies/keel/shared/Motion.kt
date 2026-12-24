package io.creies.keel.shared

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.roundToLong

/** Everything moves with these. Android turns them off by itself for whoever asks for no animations. */
val EaseOut = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private const val QUICK = 120
private const val SCREEN = 260
private const val DRAW = 650

enum class Move { Beside, Deeper, Back, Up, Down }

/** Going in comes from the right, going back returns there, and a form rises from the bottom. Between tabs there is no direction. */
fun transitionOf(move: Move): ContentTransform {
    val appear = fadeIn(tween(SCREEN, easing = EaseOut))
    val vanish = fadeOut(tween(QUICK))
    return when (move) {
        Move.Beside -> fadeIn(tween(QUICK)) togetherWith fadeOut(tween(QUICK * 3 / 4))
        Move.Deeper -> slideInHorizontally(tween(SCREEN, easing = EaseOut)) { it / 6 } + appear togetherWith slideOutHorizontally(tween(SCREEN, easing = EaseOut)) { -it / 12 } + vanish
        Move.Back -> slideInHorizontally(tween(SCREEN, easing = EaseOut)) { -it / 12 } + appear togetherWith slideOutHorizontally(tween(SCREEN, easing = EaseOut)) { it / 6 } + vanish
        Move.Up -> slideInVertically(tween(SCREEN, easing = EaseOut)) { it / 8 } + appear togetherWith vanish
        Move.Down -> appear togetherWith slideOutVertically(tween(SCREEN, easing = EaseOut)) { it / 8 } + vanish
    }
}

/** From 0 to 1, once for each `key`: a chart is drawn when it is first seen, and not again when its data is refreshed. */
@Composable
fun rememberDrawing(key: String): () -> Float {
    var drawn by rememberSaveable { mutableStateOf<String?>(null) }
    val progress = remember(key) { Animatable(if (drawn == key) 1f else 0f) }
    LaunchedEffect(key) {
        progress.animateTo(1f, tween(DRAW, easing = EaseOut))
        drawn = key
    }
    return progress::value
}

private class Roll(val from: Long, val to: Long)

/** A figure that goes from its last value to the new one. The first one appears as it is. */
@Composable
fun rolling(target: Long): Long {
    var roll by remember { mutableStateOf(Roll(target, target)) }
    val progress = remember { Animatable(1f) }
    fun now() = if (progress.value >= 1f) roll.to else roll.from + ((roll.to - roll.from) * progress.value.toDouble()).roundToLong()
    LaunchedEffect(target) {
        if (roll.to == target && progress.value >= 1f) return@LaunchedEffect
        roll = Roll(now(), target)
        progress.snapTo(0f)
        progress.animateTo(1f, tween(DRAW, easing = EaseOut))
    }
    return now()
}

/** Something is going on, without saying how much is left. */
@Composable
fun Modifier.breathing(): Modifier {
    val alpha by rememberInfiniteTransition(label = "breathing").animateFloat(1f, 0.4f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha")
    return graphicsLayer { this.alpha = alpha }
}
