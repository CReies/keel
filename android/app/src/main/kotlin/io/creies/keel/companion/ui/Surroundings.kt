package io.creies.keel.companion.ui

import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import io.creies.keel.companion.domain.Area
import io.creies.keel.companion.domain.Ledge
import io.creies.keel.companion.domain.Spot
import io.creies.keel.companion.domain.TALL
import io.creies.keel.companion.domain.WIDE
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.SolidKey

/** How far the page was moved with the finger, to go with it. */
class Drift : NestedScrollConnection {
    var y by mutableFloatStateOf(0f)
        private set

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        y += consumed.y
        return Offset.Zero
    }
}

/** Everything that is read or touched, and where the page is. */
internal class Page(val area: Area, val taken: List<Area>)

private const val AIR = 6
private const val SIDE = 8
private const val NARROWEST = WIDE + 26

/** For how long what was found is still good, in milliseconds. */
private const val FRESH = 250L

/** What everything on the page is called when it is still on its way. */
const val LOADING = "loading"

/** Reads where things are, from what is told to whoever does not see the screen. Everything it answers is in `dp`, from its corner. */
internal class Surroundings(private val view: View, val density: Float) {
    var origin = Offset.Zero
    var size = IntSize.Zero

    /** What the bar covers, and what the ground of a theme takes at the end. */
    var below = 0f
    var ground = 0f

    /** Whether the egg does not fit in this screen. */
    var isFull = false

    val width get() = size.width / density.toDouble()
    val bottom get() = size.height / density.toDouble() - below

    private var solids = emptyMap<Int, SemanticsNode>()
    private var readAt = 0L

    /** From the whole screen to the page. */
    fun spotOf(point: Offset) = Spot((point.x - origin.x) / density.toDouble(), (point.y - origin.y) / density.toDouble())

    private fun nodes() = (view as? RootForTest)?.semanticsOwner?.getAllSemanticsNodes(mergingEnabled = false).orEmpty()

    private fun solid(): Map<Int, SemanticsNode> {
        val now = SystemClock.uptimeMillis()
        if (now - readAt > FRESH) {
            readAt = now
            solids = nodes().filter { node -> node.config.getOrNull(SolidKey).let { it != null && it != Solid.Drawing } }.associateBy { it.id }
        }
        return solids
    }

    fun ledges(): List<Ledge> = solid().values.mapNotNull(::ledgeOf)

    fun find(id: Any): Ledge? = (solids[id] ?: solid()[id])?.let(::ledgeOf)

    fun seat(): Ledge? = solid().values.firstOrNull { it.config.getOrNull(SolidKey) == Solid.Seat }?.let(::ledgeOf)

    /** It fits over it, its edge is in sight and the floor is further down. */
    private fun ledgeOf(node: SemanticsNode): Ledge? {
        if (!node.layoutInfo.isAttached || !node.layoutInfo.isPlaced) return null
        val seen = node.boundsInRoot
        if (seen.top > node.positionInRoot.y + 1) return null
        val top = (seen.top - origin.y) / density.toDouble()
        val fits = seen.width >= NARROWEST * density && top > TALL && top < bottom - 12
        return if (fits) Ledge(node.id, top, (seen.left - origin.x) / density.toDouble(), (seen.right - origin.x) / density.toDouble()) else null
    }

    private fun areaOf(node: SemanticsNode, air: Int): Area? {
        val r = node.boundsInRoot
        if (r.width <= 0 || r.height <= 0) return null
        fun at(pixels: Float) = pixels / density.toDouble()
        return Area(at(r.left - origin.x) - air, at(r.top - origin.y) - air, at(r.right - origin.x) + air, at(r.bottom - origin.y) + air)
    }

    /** Nothing while the page is still on its way. */
    fun page(): Page? {
        val nodes = nodes()
        if (size == IntSize.Zero || nodes.any { it.config.getOrNull(SemanticsProperties.TestTag) == LOADING }) return null
        val scrolls = nodes.filter { SemanticsProperties.VerticalScrollAxisRange in it.config }.mapNotNull { areaOf(it, 0) }
        val whole = scrolls.maxByOrNull { (it.right - it.left) * (it.bottom - it.top) } ?: Area(0.0, 0.0, width, bottom)
        val area = Area(whole.left + SIDE, whole.top + SIDE, whole.right - SIDE, minOf(whole.bottom, bottom) - ground - SIDE)
        return Page(area, nodes.filter(::isTaken).mapNotNull { areaOf(it, AIR) })
    }

    private fun isTaken(node: SemanticsNode): Boolean {
        val c = node.config
        if (c.getOrNull(SemanticsProperties.TestTag) == EGG_TAG) return false
        return SemanticsProperties.Text in c || SemanticsProperties.EditableText in c || SemanticsProperties.ContentDescription in c ||
            SemanticsProperties.ProgressBarRangeInfo in c || SemanticsProperties.Role in c || SemanticsActions.OnClick in c ||
            c.getOrNull(SolidKey).let { it == Solid.Line || it == Solid.Drawing }
    }
}
