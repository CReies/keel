package io.creies.keel.companion.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.creies.keel.R
import io.creies.keel.companion.domain.Area
import io.creies.keel.companion.domain.SPOT
import io.creies.keel.companion.domain.eggs
import io.creies.keel.companion.domain.hash
import io.creies.keel.companion.domain.oneMore
import io.creies.keel.companion.domain.screensOn
import io.creies.keel.companion.domain.spotIn
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal const val EGG_TAG = "egg"

/** Between one look and the next, in milliseconds: first what is still arriving is waited for. */
private const val SOON = 600L
private const val LATER = 3000L

/** As the web calls them, to hide in the same one. In the list of transactions there is no room. */
private fun nameOf(place: Place): String? = when (place) {
    is Place.Panel -> "/"
    Place.Accounts -> "/cuentas"
    Place.Cards -> "/tarjetas"
    Place.Investments -> "/inversiones"
    Place.Loans -> "/prestamos"
    Place.Installments -> "/cuotas"
    Place.Goals -> "/objetivos"
    is Place.Budgets -> "/presupuestos"
    Place.Calendar -> "/calendario"
    Place.Settings -> "/ajustes"
    else -> null
}

/** Where it is, how far the page had been moved then and the part of the page where it is seen. */
private class Spot(val at: Area, val drift: Float, val page: Area, val which: Int)

/** It hides in an empty place of one screen, and goes with the page. */
@Composable
internal fun Egg(here: Place, around: Surroundings, drift: Drift) {
    val session = LocalSession.current
    val look by session.wardrobe.look.collectAsState()
    val hiding by session.device.pets.eggs.collectAsState()
    val name = nameOf(here)
    val found = look.eggs
    val day = remember(here) { today() }
    val key = "$day $found"
    // How many screens were left behind today because it did not fit in them.
    val skipped = if (hiding.first == key) hiding.second else 0
    val screens = remember(key) { screensOn(day, found) }
    val isHere = screens[skipped % screens.size] == name
    var spot by remember(key, name) { mutableStateOf<Spot?>(null) }
    var last by remember { mutableStateOf<Spot?>(null) }

    LaunchedEffect(key, name, isHere) {
        if (!isHere) return@LaunchedEffect
        repeat(Int.MAX_VALUE) { round ->
            delay(if (round < 3) SOON else LATER)
            val page = around.page() ?: return@repeat
            val moved = spot?.let { (drift.y - it.drift) / around.density } ?: 0f
            // Out of sight it waits where it was. What arrived later may have taken its place.
            val now = spot?.at?.let { Area(it.left, it.top + moved, it.right, it.bottom + moved) }
            if (now != null && (!now.touches(page.area) || page.taken.none(now::touches))) return@repeat
            spot = spotIn(page.area, page.taken, hash("$key $name"))?.let { Spot(it, drift.y, page.area, found % DIFFERENT) }
            around.isFull = spot == null
        }
    }
    DisposableEffect(key, name, isHere) {
        around.isFull = false
        onDispose {
            if (isHere && around.isFull) session.device.pets.setEggs(key, skipped + 1)
            around.isFull = false
        }
    }

    fun find() {
        last = spot
        spot = null
        // Never twice in a row in the same screen.
        session.device.pets.setEggs("$day ${found + 1}", if (screensOn(day, found + 1).first() == name) 1 else 0)
        session.dresser.change(oneMore(look))
        session.notices.found(found + 1)
    }
    val picture = if (isHere || last != null) rememberPicture(R.drawable.eggs) else null
    spot?.takeIf { isHere && picture != null }?.let { s ->
        Hidden(s, drift) {
            Canvas(
                Modifier.size(SPOT.dp).clickable(remember { MutableInteractionSource() }, null, onClick = ::find)
                    .testTag(EGG_TAG).semantics { contentDescription = tr("Huevo escondido") },
            ) { drawEgg(picture!!, s.which) }
        }
    }
    last?.let { s ->
        val way = remember(s) { Animatable(0f) }
        LaunchedEffect(s) {
            way.animateTo(1f, tween(600))
            last = null
        }
        Hidden(s, drift) {
            Canvas(Modifier.size(SPOT.dp).graphicsLayer { translationY = -26.dp.toPx() * way.value }) { if (picture != null) drawEgg(picture, s.which, 1f - way.value) }
        }
    }
}

/** Under what is over the page it is not seen. */
@Composable
private fun Hidden(s: Spot, drift: Drift, content: @Composable () -> Unit) = Box(
    Modifier.offset(0.dp, s.page.top.dp).size((s.page.right + 8).dp, (s.page.bottom - s.page.top).dp).clipToBounds(),
) {
    Box(Modifier.offset { IntOffset(s.at.left.dp.roundToPx(), ((s.at.top - s.page.top).dp.toPx() + drift.y - s.drift).roundToInt()) }) { content() }
}
