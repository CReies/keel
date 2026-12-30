package io.creies.keel.app

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.companion.ui.Den
import io.creies.keel.companion.ui.Face
import io.creies.keel.companion.ui.bankerName
import io.creies.keel.companion.ui.pullsOut
import io.creies.keel.companion.ui.tenant
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.effects.Behind
import io.creies.keel.core.design.effects.haloAlpha
import io.creies.keel.core.design.effects.pane
import io.creies.keel.core.design.effects.scenery
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Navigator
import io.creies.keel.navigation.Place
import io.creies.keel.transactions.domain.Form

@Composable
internal fun BottomBar(navigator: Navigator, behind: Behind?, den: Den, modifier: Modifier) {
    val root = navigator.places.getOrNull(1) ?: Place.Accounts
    val haptic = LocalHapticFeedback.current
    val round = finish.corners.bar
    val cards = finish.cards
    val around = when {
        cards == Cards.Glass -> Modifier.navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 8.dp).pane(behind, round)
        round == 0.dp -> (scenery?.let { Modifier.background(if (it.isOwn) palette.sheet else palette.paper) } ?: Modifier).navigationBarsPadding()
        else -> Modifier.clip(RoundedCornerShape(topStart = round, topEnd = round)).background(palette.sheet).navigationBarsPadding()
    }
    val lit = cards == Cards.Lit
    val light = palette.accent.copy(alpha = haloAlpha * 0.6f)
    // The light of the line falls on the page, above it.
    val shining = if (!lit) Modifier else Modifier.drawBehind {
        val up = 12.dp.toPx()
        drawRect(Brush.verticalGradient(listOf(light.copy(alpha = 0f), light), -up, 0f), Offset(0f, -up), Size(size.width, up))
    }
    Column(modifier.then(shining).then(around)) {
        if (lit) Rule(palette.accent, finish.border)
        if (round == 0.dp && !lit) Rule()
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab(tr("Cuentas"), Pictures.Wallet, root !is Place.Movements && root !is Place.Panel && root !is Place.Banker) { navigator.tab(Place.Accounts) }
            Tab(tr("Movimientos"), Pictures.Entries, root is Place.Movements) { navigator.tab(Place.Movements()) }
            Box(Modifier.weight(1f), Alignment.Center) {
                IconAction(Pictures.Plus, tr("Registrar"), Modifier.size(56.dp, 48.dp).testTag("record"), strong = true) {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    navigator.open(Place.Record(Form(), SystemClock.elapsedRealtime()))
                }
            }
            Tab(tr("Panel"), Pictures.Pie, root is Place.Panel) { navigator.tab(Place.Panel()) }
            val tenant = tenant()
            val face: (@Composable () -> Unit)? = if (tenant == null) null else ({ Face(tenant, den) })
            Tab(bankerName().name, Pictures.Chat, root is Place.Banker, if (tenant == null) Modifier else Modifier.pullsOut(den), face) { navigator.tab(Place.Banker()) }
        }
    }
}

@Composable
private fun RowScope.Tab(
    name: String, icon: ImageVector, on: Boolean, touched: Modifier = Modifier,
    /** In the place of the icon. */ face: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    val color by animateColorAsState(if (on) palette.ink else palette.muted, label = "tab")
    val pill by animateColorAsState(if (on) palette.track else palette.track.copy(alpha = 0f), label = "pill")
    Column(
        Modifier.weight(1f).selectable(on, role = Role.Tab, onClick = onClick).then(touched).heightIn(min = 52.dp),
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        if (face != null) Box(Modifier.background(pill, CircleShape).padding(horizontal = 11.dp)) { face() }
        else Icon(icon, null, Modifier.background(pill, CircleShape).padding(horizontal = 14.dp, vertical = 3.dp).size(22.dp), color)
        Text(name, color = color, fontWeight = if (on) Strong else null, fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}
