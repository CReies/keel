package io.creies.keel.companion.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.companion.domain.Extra
import io.creies.keel.companion.domain.Friend
import io.creies.keel.companion.domain.Spot
import io.creies.keel.companion.domain.TALL
import io.creies.keel.companion.domain.WIDE
import io.creies.keel.core.design.effects.rememberEffects
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession

/** How long it takes to go in, in milliseconds. */
private const val GOES_IN = 180

/** Who was chosen, on its own around the page. It only decorates: whoever does not see it misses nothing. */
@Composable
internal fun Walker(friend: Friend, name: String?, here: Place, around: Surroundings, drift: Drift, den: Den, isHidden: Boolean) {
    val session = LocalSession.current
    val pets = session.device.pets
    val stage = remember(friend) { Stage(friend, around, drift, den) { !pets.knowsDoor } }
    val moves by session.device.effects.collectAsState()
    val spares by session.device.effectsSpare.collectAsState()
    val isStill = !rememberEffects(moves, spares, needed = true)
    val mood = LocalAttendance.current.mood
    val inChat = here is Place.Banker
    LaunchedEffect(stage, isStill) { stage.life.beStill(isStill) }
    LaunchedEffect(stage, inChat) { stage.life.visit(inChat) }
    LaunchedEffect(stage, mood) { stage.life.feel(mood) }
    DisposableEffect(stage) {
        den.enter(stage)
        onDispose { den.leave(stage) }
    }
    val shrink = remember(stage) { Animatable(1f) }
    LaunchedEffect(stage.isGoingIn) {
        if (!stage.isGoingIn) return@LaunchedEffect
        shrink.animateTo(0.2f, tween(GOES_IN))
        pets.learnDoor()
        pets.setOut(false)
        session.notices.say(tr("{name} está en casa. Para que salga, arrástrala desde su icono.", "name" to (name ?: tr("Tu mascota")))) { pets.setOut(true) }
    }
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
    // Held, it goes over the bar: whoever draws the door draws it too.
    LaunchedEffect(stage.isHeld, picture) {
        den.carried = if (!stage.isHeld) null else ({
            stage.beat
            val life = stage.life
            val x = life.x.dp.toPx()
            val y = life.y.dp.toPx()
            scale(shrink.value, Offset(x, y - (TALL / 2).dp.toPx())) { drawFriend(picture, friend, life.frame, x, y, life.direction) }
        })
    }
    Canvas(Modifier.fillMaxSize()) {
        stage.beat
        val now = SystemClock.uptimeMillis()
        stage.messes.forEach { drawExtra(sheet, it.what, it.x.dp.toPx(), it.y.dp.toPx() + stage.shiftOf(it)) }
        val life = stage.life
        if (den.carried == null) drawFriend(picture, friend, life.frame, life.x.dp.toPx(), (life.y - life.hop).dp.toPx(), life.direction)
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

/** A touch makes it answer, and with the finger it goes wherever it is taken or thrown. */
private suspend fun PointerInputScope.grab(stage: Stage) = awaitEachGesture {
    val down = awaitFirstDown()
    down.consume()
    val pace = VelocityTracker()
    var isHeld = false
    var at = spotOf(stage, down.position)
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
        pace.addPosition(change.uptimeMillis, change.position)
        isHeld = isHeld || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
        change.consume()
        if (!change.pressed) break
        if (!isHeld) continue
        at = spotOf(stage, change.position)
        stage.hold(at)
    }
    if (isHeld) {
        val speed = pace.calculateVelocity()
        stage.letGo(at, speed.x / density.toDouble(), speed.y / density.toDouble())
    } else stage.poke()
}

/** Where on the page that is of the place where it is grabbed. */
private fun Density.spotOf(stage: Stage, point: Offset) = Spot(stage.gripX - WIDE / 2 + point.x / density, stage.gripY - TALL + point.y / density)
