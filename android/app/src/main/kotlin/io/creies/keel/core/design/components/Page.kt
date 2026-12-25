package io.creies.keel.core.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.effects.LocalEffects
import io.creies.keel.core.design.effects.TALL
import io.creies.keel.core.design.effects.below
import io.creies.keel.core.design.effects.ground
import io.creies.keel.core.design.effects.scenery
import kotlin.math.max

/** The room that is kept for the ground, where a page ends. */
private val groundRoom: Dp @Composable get() = if (scenery?.scene?.ground == true) (TALL + 8).dp else 0.dp

/** A page that goes down. It ends with the ground, if there is one: below what there is to read, and never behind it. */
@Composable
fun Page(
    modifier: Modifier, bottom: Dp, state: LazyListState = rememberLazyListState(), sides: Dp = 0.dp, gap: Dp = 0.dp,
    content: LazyListScope.() -> Unit,
) {
    val s = scenery
    val moves = LocalEffects.current
    val under = below
    val drawn = if (s?.scene?.ground != true) modifier else modifier.drawBehind {
        if (!s.isReady) return@drawBehind
        val page = state.layoutInfo
        val last = page.visibleItemsInfo.lastOrNull() ?: return@drawBehind
        if (last.index != page.totalItemsCount - 1) return@drawBehind
        val end = max((last.offset + last.size + page.afterContentPadding).toFloat(), size.height)
        val y = end - (under + TALL.dp).toPx()
        if (y < size.height) clipRect { ground(s.drawing.ground ?: return@clipRect, y, s, moves) }
    }
    LazyColumn(drawn, state, PaddingValues(sides, 0.dp, sides, bottom + under + groundRoom), verticalArrangement = Arrangement.spacedBy(gap), content = content)
}

/** The same, for the content of a page that is all there from the start. After `verticalScroll`. */
@Composable
fun Modifier.ends(bottom: Dp): Modifier {
    val s = scenery
    val moves = LocalEffects.current
    val under = below
    val drawn = if (s?.scene?.ground != true) this else drawBehind {
        if (s.isReady) s.drawing.ground?.let { ground(it, size.height - (under + TALL.dp).toPx(), s, moves) }
    }
    return drawn.padding(bottom = bottom + under + groundRoom)
}
