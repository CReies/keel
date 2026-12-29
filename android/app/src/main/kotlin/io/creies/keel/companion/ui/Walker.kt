package io.creies.keel.companion.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.companion.domain.Extra
import io.creies.keel.companion.domain.Friend
import io.creies.keel.companion.domain.TALL
import io.creies.keel.companion.domain.WIDE
import io.creies.keel.core.design.effects.rememberEffects
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession

/** Who was chosen, on its own around the page. It only decorates: whoever does not see it misses nothing. */
@Composable
internal fun Walker(friend: Friend, name: String?, here: Place, around: Surroundings, drift: Drift, isHidden: Boolean) {
    val session = LocalSession.current
    val stage = remember(friend) { Stage(friend, around, drift) }
    val moves by session.device.effects.collectAsState()
    val spares by session.device.effectsSpare.collectAsState()
    val isStill = !rememberEffects(moves, spares, needed = true)
    val mood = LocalAttendance.current.mood
    val inChat = here is Place.Banker
    LaunchedEffect(stage, isStill) { stage.life.beStill(isStill) }
    LaunchedEffect(stage, inChat) { stage.life.visit(inChat) }
    LaunchedEffect(stage, mood) { stage.life.feel(mood) }
    // What it left was on that page.
    LaunchedEffect(stage, here) { stage.messes.clear() }
    // Something to fill in covers the page, and there it would only be in the way.
    if (isHidden) return
    LaunchedEffect(stage) { stage.live() }
    // What it stands on moves with the page.
    LaunchedEffect(stage) { snapshotFlow { drift.y }.collect { stage.nudge() } }

    val picture = rememberPicture(friend) ?: return
    // What they leave behind is in the one of Keel.
    val sheet = rememberPets() ?: return
    Canvas(Modifier.fillMaxSize()) {
        stage.beat
        val now = SystemClock.uptimeMillis()
        stage.messes.forEach { drawExtra(sheet, it.what, it.x.dp.toPx(), it.y.dp.toPx() + stage.shiftOf(it)) }
        val life = stage.life
        drawFriend(picture, friend, life.frame, life.x.dp.toPx(), (life.y - life.hop).dp.toPx(), life.direction)
        stage.puffs.forEach {
            val t = ((now - it.born) / PUFF.toFloat()).coerceIn(0f, 1f)
            val x = it.x.dp.toPx()
            val y = it.y.dp.toPx()
            if (it.what == Extra.Fire0) drawExtra(sheet, if ((t * 12).toInt() % 2 == 0) Extra.Fire0 else Extra.Fire1, x, y, it.direction)
            else drawExtra(sheet, it.what, x + 8.dp.toPx() * t, y - 30.dp.toPx() * t, alpha = 1 - t)
        }
    }
    stage.messes.forEach { mess ->
        key(mess) {
            Box(
                Modifier.size(40.dp, 28.dp).graphicsLayer {
                    translationX = (mess.x - 20).dp.toPx()
                    translationY = (mess.y - 28).dp.toPx() + stage.shiftOf(mess)
                }.pointerInput(mess) { detectTapGestures { stage.clean(mess) } },
            )
        }
    }
    Box(
        Modifier.size(WIDE.dp, TALL.dp).graphicsLayer {
            translationX = (stage.gripX - WIDE / 2).dp.toPx()
            translationY = (stage.gripY - TALL).dp.toPx()
        }.pointerInput(stage) { grab(stage) }.testTag("companion"),
    )
    stage.words?.let { Above(stage, 56) { Said(it) } }
    if (stage.offers) Above(stage, 92) {
        PutAway {
            session.device.setCompanionOut(false)
            session.notices.say(tr("{name} te espera en Ajustes → Banker", "name" to (name ?: tr("Tu mascota")))) { session.device.setCompanionOut(true) }
        }
    }
}

/** Over it, and whole even next to an edge. */
@Composable
private fun Above(stage: Stage, up: Int, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
    Box(
        Modifier.align(Alignment.TopStart).graphicsLayer {
            stage.beat
            val edge = 8.dp.toPx()
            val last = (stage.floor().right.dp.toPx() - size.width - edge).coerceAtLeast(edge)
            translationX = (stage.life.x.dp.toPx() - size.width / 2).coerceIn(edge, last)
            translationY = ((stage.life.y - up).dp.toPx() - size.height).coerceAtLeast(0f)
        },
    ) { content() }
}

@Composable
private fun Said(text: String) = Text(
    text,
    Modifier.clearAndSetSemantics {}.widthIn(max = 224.dp).background(palette.ink, RoundedCornerShape(12.dp)).padding(horizontal = 11.dp, vertical = 5.dp),
    palette.paper, fontSize = 15.sp,
)

@Composable
private fun PutAway(onClick: () -> Unit) {
    val round = RoundedCornerShape(22.dp)
    Box(
        Modifier.clip(round).background(palette.paper).border(1.dp, palette.rule, round).clickable(role = Role.Button, onClick = onClick)
            .testTag("put-away").heightIn(min = 44.dp).padding(horizontal = 16.dp),
        Alignment.Center,
    ) { Text(tr("Guardar"), color = palette.ink, fontSize = 15.sp) }
}

/** A touch makes it answer, and with the finger it goes wherever it is taken or thrown. */
private suspend fun PointerInputScope.grab(stage: Stage) = awaitEachGesture {
    val down = awaitFirstDown()
    down.consume()
    val pace = VelocityTracker()
    var isHeld = false
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
        pace.addPosition(change.uptimeMillis, change.position)
        isHeld = isHeld || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
        change.consume()
        if (!change.pressed) break
        if (!isHeld) continue
        val at = change.position / density
        stage.life.hold(stage.gripX - WIDE / 2 + at.x, stage.gripY - TALL + at.y + TALL * 0.6)
        stage.nudge()
    }
    if (isHeld) {
        val speed = pace.calculateVelocity()
        stage.life.drop(speed.x / density.toDouble(), speed.y / density.toDouble())
        stage.nudge()
    } else stage.poke()
}
