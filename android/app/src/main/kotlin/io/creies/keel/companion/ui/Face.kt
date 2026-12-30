package io.creies.keel.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.creies.keel.R
import io.creies.keel.companion.domain.FRAME_HEIGHT
import io.creies.keel.companion.domain.FRAME_WIDTH
import io.creies.keel.companion.domain.Frame
import io.creies.keel.companion.domain.Friend
import io.creies.keel.companion.domain.Pet
import io.creies.keel.companion.domain.company
import io.creies.keel.companion.domain.isUnlocked
import io.creies.keel.core.design.theme.isDark
import io.creies.keel.core.design.theme.palette
import io.creies.keel.session.LocalSession
import io.creies.keel.session.PetPreferences
import kotlin.math.roundToInt

/** Of a face in its picture, in pixels. `web/scripts/portraits.ts` paints a column for each pet: awake, and asleep under it. */
private const val FACE = 96

/** Who lives in the icon of the Banker, if there is somebody. */
@Composable
internal fun tenant(): Friend? {
    val look by LocalSession.current.wardrobe.look.collectAsState()
    val pet = look.company.pet
    return friends().find { it.id == pet }.takeIf { look.isUnlocked }
}

/** Who keeps the Banker company, as its icon: with its eyes shut while it is at home. */
@Composable
internal fun Face(friend: Friend, den: Den) {
    val isOut by LocalSession.current.device.pets.isOut.collectAsState()
    val portraits = if (friend is Pet) rememberPicture(if (isDark) R.drawable.portraits_dark else R.drawable.portraits_light) else rememberPicture(friend)
    DisposableEffect(den) { onDispose { den.icon = null } }
    val round = Modifier.size(28.dp).onGloballyPositioned { den.icon = it.boundsInRoot() }.clip(CircleShape)
    Canvas(if (friend is Pet) round else round.background(palette.track)) {
        val picture = portraits ?: return@Canvas
        val wide = size.width.roundToInt()
        if (friend is Pet) {
            drawImage(picture, IntOffset(friend.ordinal * FACE, if (isOut) 0 else FACE), IntSize(FACE, FACE), dstSize = IntSize(wide, wide), filterQuality = FilterQuality.High)
        } else {
            val tall = wide * FRAME_HEIGHT / FRAME_WIDTH
            val from = IntOffset(friend.column(if (isOut) Frame.Sit0 else Frame.Sleep0) * FRAME_WIDTH, friend.row * FRAME_HEIGHT)
            drawImage(picture, from, IntSize(FRAME_WIDTH, FRAME_HEIGHT), IntOffset(0, (wide - tall) / 2), IntSize(wide, tall), filterQuality = FilterQuality.None)
        }
    }
}

/** While it is at home, it is pulled out of here with the finger. A touch still does what it did. */
internal fun Modifier.pullsOut(den: Den): Modifier = composed {
    val pets = LocalSession.current.device.pets
    val place = remember { Whereabouts() }
    onGloballyPositioned { place.at = it }.pointerInput(den, pets) { pull(den, pets, place) }
}

private class Whereabouts {
    var at: LayoutCoordinates? = null

    fun onScreen(point: Offset) = at?.takeIf { it.isAttached }?.localToRoot(point)
}

private suspend fun PointerInputScope.pull(den: Den, pets: PetPreferences, place: Whereabouts) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    if (pets.isOut.value) return@awaitEachGesture
    var isPulled = false
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            isPulled = isPulled || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            if (isPulled) change.consume()
            if (!change.pressed) break
            if (!isPulled) continue
            place.onScreen(change.position)?.let(den::carry)
            if (!pets.isOut.value) pets.setOut(true)
        }
    } finally {
        den.letGo()
    }
}
