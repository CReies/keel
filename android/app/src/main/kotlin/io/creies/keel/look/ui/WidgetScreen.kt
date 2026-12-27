package io.creies.keel.look.ui

import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.creies.keel.look.domain.WidgetStyle
import io.creies.keel.canPlaceWidget
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.ends
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.lookOf
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.placeWidget
import io.creies.keel.restyleWidgets
import io.creies.keel.session.LocalSession

/** How the widget looks. What is chosen changes at once on the home screen. */
@Composable
fun WidgetScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val corner = RoundedCornerShape(finish.corners.card + 4.dp)
    val chosen by session.device.widgetStyle.collectAsState()
    Header("Widget", onBack = navigator::back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).ends(32.dp).padding(horizontal = Edge), Arrangement.spacedBy(14.dp)) {
        Muted("Registra desde la pantalla de inicio, sin buscar la app. No muestra tus saldos.")
        if (remember { canPlaceWidget(context) }) Action("Poner el widget", Modifier.testTag("place-widget"), Look.Strong) { placeWidget(context) }
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(14.dp)) {
            WidgetStyle.entries.forEach { style ->
                val on = style == chosen
                Column(
                    Modifier.fillMaxWidth().clip(corner).background(palette.sheet).border(if (on) 2.dp else finish.border, if (on) palette.accent else palette.rule, corner)
                        .selectable(on, role = Role.RadioButton) {
                            session.device.setWidgetStyle(style)
                            restyleWidgets(context, style)
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        }.testTag("style-${style.name}").padding(14.dp),
                    Arrangement.spacedBy(4.dp),
                ) {
                    Text(style.label, fontWeight = Strong)
                    Muted(style.help)
                    Preview(style)
                }
            }
        }
    }
}

/** The widget itself, drawn by Android as on the home screen. */
@Composable
private fun Preview(style: WidgetStyle) = Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(68.dp).clearAndSetSemantics {}) {
    AndroidView({ context -> FrameLayout(context).apply { addView(lookOf(context, style).apply(context, this)) } }, Modifier.fillMaxSize())
}
