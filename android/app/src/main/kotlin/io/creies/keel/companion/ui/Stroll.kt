package io.creies.keel.companion.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.companion.domain.Frame
import io.creies.keel.companion.domain.OwnPet
import io.creies.keel.companion.domain.Step
import io.creies.keel.companion.domain.strollAt
import io.creies.keel.core.design.effects.rememberEffects
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.session.LocalSession
import kotlinx.coroutines.delay

/** Between two pictures, in milliseconds. */
private const val OFTEN = 40L

/** One that is not here yet, coming and going. Without animations it only sits. */
@Composable
internal fun Stroll(pet: OwnPet) {
    val device = LocalSession.current.device
    val moves by device.effects.collectAsState()
    val spares by device.effectsSpare.collectAsState()
    val isMoving = rememberEffects(moves, spares, needed = true)
    val start = remember(pet) { SystemClock.uptimeMillis() }
    var now by remember(pet) { mutableLongStateOf(start) }
    LaunchedEffect(pet, isMoving) {
        while (isMoving) {
            delay(OFTEN)
            withFrameNanos {}
            now = SystemClock.uptimeMillis()
        }
    }
    val picture = rememberPicture(pet)
    Canvas(Modifier.fillMaxWidth().height(92.dp).border(1.dp, palette.border, finish.control).clipToBounds().testTag("pet-stroll")) {
        if (picture == null) return@Canvas
        val width = size.width / density.toDouble()
        val step = if (isMoving) strollAt((now - start) / 1000.0, width) else Step(width / 2, 1, Frame.Sit0)
        drawFriend(picture, pet, step.frame, step.x.dp.toPx(), size.height - 1.dp.toPx(), step.direction)
    }
}
