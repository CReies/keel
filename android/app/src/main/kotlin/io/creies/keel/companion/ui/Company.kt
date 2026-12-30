package io.creies.keel.companion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import io.creies.keel.companion.domain.Friend
import io.creies.keel.companion.domain.Mood
import io.creies.keel.companion.domain.Pet
import io.creies.keel.companion.domain.chosen
import io.creies.keel.companion.domain.company
import io.creies.keel.companion.domain.isUnlocked
import io.creies.keel.core.design.effects.TALL
import io.creies.keel.core.design.effects.below
import io.creies.keel.core.design.effects.scenery
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.isForm
import io.creies.keel.session.LocalSession
import kotlinx.coroutines.delay

/** What is going on in the chat, for whoever keeps the Banker company. */
class Attendance {
    var mood by mutableStateOf(Mood.Calm)
}

val LocalAttendance = staticCompositionLocalOf { Attendance() }

/** How the Banker is called, and how something is told to it. */
@Immutable
class BankerName(private val given: String?) {
    val name get() = given ?: tr("Banker")
    val the get() = given ?: tr("El Banker")
    val to get() = if (given == null) tr("al Banker") else tr("a {name}", "name" to given)
}

@Composable
fun bankerName(): BankerName {
    val look by LocalSession.current.wardrobe.look.collectAsState()
    return remember(look) { BankerName(look.company.name) }
}

/** Those there are to choose from: the ones of Keel and those that the person brought. */
@Composable
internal fun friends(): List<Friend> {
    val own by LocalSession.current.companions.all.collectAsState()
    return remember(own) { Pet.entries + own.orEmpty() }
}

/** Whether somebody walks around on this phone. */
@Composable
fun hasCompany(): Boolean {
    val session = LocalSession.current
    val look by session.wardrobe.look.collectAsState()
    val out by session.device.pets.isOut.collectAsState()
    val pet = look.company.pet
    return friends().any { it.id == pet } && out && look.isUnlocked
}

/** After the first screen: opening Keel never waits for it. */
private const val REST = 1200L

/** The egg until it is found enough times, and then who was chosen. It goes over the page. */
@Composable
fun Company(here: Place, drift: Drift, den: Den, modifier: Modifier = Modifier) {
    val session = LocalSession.current
    val look by session.wardrobe.look.collectAsState()
    val out by session.device.pets.isOut.collectAsState()
    var isRested by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(REST)
        isRested = true
    }
    if (!isRested) return
    val density = LocalDensity.current
    val view = LocalView.current
    val around = remember(view, density) { Surroundings(view, density.density) }
    val covered = below.value
    val ground = if (scenery?.scene?.ground == true) TALL + 8 else 0f
    SideEffect {
        around.below = covered
        around.ground = ground
    }
    var isPlaced by remember(around) { mutableStateOf(false) }
    Box(
        modifier.fillMaxSize().onGloballyPositioned {
            around.origin = it.positionInRoot()
            around.size = it.size
            isPlaced = true
        },
    ) {
        if (!isPlaced) return@Box
        val company = look.company
        val friend = friends().find { it.id == company.pet }
        when {
            !look.isUnlocked -> Egg(here, around, drift)
            friend != null && out -> Walker(friend, company.name, here, around, drift, den, isHidden = here.isForm)
        }
    }
    if (look.isUnlocked && !look.company.asked && here is Place.Banker) FirstTime { name, pet -> session.dresser.change(chosen(name, pet)) }
}
