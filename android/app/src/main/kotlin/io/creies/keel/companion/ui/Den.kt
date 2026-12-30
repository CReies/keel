package io.creies.keel.companion.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import io.creies.keel.companion.domain.Spot

/** What joins the page, where it walks, with the icon of the Banker, where it lives. Only from the main thread. */
class Den {
    /** The icon, on the whole screen. */
    internal var icon: Rect? = null

    /** Where the door is, in `dp` of the page. It stays there while it goes out of sight. */
    internal var door by mutableStateOf(Spot(0.0, 0.0))
    internal var isDoorSeen by mutableStateOf(false)
    internal var isDoorOpen by mutableStateOf(false)

    /** Draws it over the bar, while it is held. */
    internal var carried by mutableStateOf<(DrawScope.() -> Unit)?>(null)

    private var stage: Stage? = null

    /** A finger that began on the icon, on the whole screen. */
    private var finger: Offset? = null

    /** It may still be on its way: then it appears where the finger is by then. */
    internal fun carry(at: Offset) {
        finger = at
        stage?.holdAt(at)
    }

    internal fun letGo() {
        val at = finger ?: return
        finger = null
        stage?.letGoAt(at)
    }

    internal fun enter(stage: Stage) {
        this.stage = stage
        finger?.let(stage::holdAt)
    }

    internal fun leave(stage: Stage) {
        if (this.stage !== stage) return
        this.stage = null
        carried = null
        isDoorSeen = false
        isDoorOpen = false
    }
}
