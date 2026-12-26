package io.creies.keel.core.design.theme

import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser

/**
 * What there is to see around the page: always behind, and nobody touches it. What passes behind a text is soft; the
 * strong colors have a room of their own. The drawings are in `Drawings.kt`, in dp, made from `themes/adornments.json`.
 */
enum class Dye { Own, Flake0, Flake1, Strong0, Strong1, Strong2, Strong3, Wood, Flame, Paper, Sheet }
enum class Moves { None, Spin, Twinkle, Flicker, Sway, Beat, Burst }

/** `stroke` is how wide its line is; without it, it is filled. `x` and `y` are where it moves from. */
class Piece(
    val d: String, val dye: Dye, val stroke: Float = 0f, val alpha: Float = 1f, /** From its center to nothing. */ val fades: Boolean = false,
    val move: Moves = Moves.None, val x: Float = 0f, val y: Float = 0f, val phase: Float = 0f,
) {
    val path: Path by lazy(LazyThreadSafetyMode.NONE) { PathParser().parsePathString(d).toPath() }
}

class Art(val width: Float, val pieces: List<Piece>)
class Wave(val y: Float, val dye: Dye, val phase: Float, val speed: Float)
class Reach(private val from: Float, val to: Float) {
    fun at(part: Float) = from + (to - from) * part
}

/** In dp, seconds and degrees. `count` is for a screen of 390 by 844. */
class Falls(
    val shapes: List<Shape>, val count: Int, val size: Map<Shape, Reach>, val speed: Reach, val wind: Reach,
    val swayX: Float, val swayY: Float, val spin: Float, val tilt: Float,
)
class Ground(val left: Art? = null, val middle: Art? = null, val right: Art? = null, val waves: List<Wave> = emptyList())
class Drawing(
    val falls: Falls, val drift: List<Piece> = emptyList(), val waves: List<Wave> = emptyList(),
    val corner: List<Piece> = emptyList(), val edge: Art? = null, val ground: Ground? = null,
)
