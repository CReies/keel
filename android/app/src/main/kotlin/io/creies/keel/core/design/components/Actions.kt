package io.creies.keel.core.design.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.effects.halo
import io.creies.keel.core.design.effects.haloAlpha
import io.creies.keel.core.design.effects.shine
import io.creies.keel.core.design.effects.springy
import io.creies.keel.core.design.theme.Controls
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr

enum class Look { Strong, Plain, Quiet, Danger }

@Composable
fun Action(text: String, modifier: Modifier = Modifier, look: Look = Look.Plain, enabled: Boolean = true, onClick: () -> Unit) {
    val p = palette
    val f = finish
    val quiet = look == Look.Quiet || look == Look.Danger
    val glass = look == Look.Plain && f.controls == Controls.Glass
    val soft = look == Look.Plain && f.controls == Controls.Soft
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = (if (look == Look.Strong && enabled) modifier.glow(source) else modifier).springy(source).defaultMinSize(minHeight = 48.dp).semantics { role = Role.Button },
        enabled = enabled,
        shape = f.button,
        color = if (look == Look.Strong) p.fill.copy(alpha = if (enabled) 1f else 0.6f) else if (soft) p.track else if (glass) p.sheet.copy(alpha = f.surface) else Color.Transparent,
        contentColor = when (look) {
            Look.Strong -> p.onFill
            Look.Plain -> p.ink
            Look.Quiet -> p.muted
            Look.Danger -> p.alert
        }.let { if (enabled || look == Look.Strong) it else p.muted.copy(alpha = 0.6f) },
        border = if (quiet || soft || look == Look.Strong) null else BorderStroke(f.border, if (glass) shine else if (enabled) p.border else p.rule),
        interactionSource = source,
    ) {
        Box(Modifier.padding(horizontal = if (quiet) 10.dp else 16.dp, vertical = 8.dp), Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** In the theme that is lit, a strong button shines, and more under the finger. */
@Composable
private fun Modifier.glow(source: MutableInteractionSource): Modifier {
    val f = finish
    if (f.glow == 0.dp) return this
    val pressed by source.collectIsPressedAsState()
    val radius by animateDpAsState(if (pressed) f.glow * 1.4f else f.glow * 0.7f, tween(f.time(140)), label = "glow")
    return halo(palette.fill.copy(alpha = if (pressed) 0.85f else haloAlpha), radius, f.corners.button)
}

@Composable
fun IconAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, strong: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val p = palette
    val source = remember { MutableInteractionSource() }
    IconButton(onClick, modifier.size(48.dp).springy(source).then(if (strong) Modifier.glow(source).clip(finish.button).background(p.fill) else Modifier), enabled, interactionSource = source) {
        Icon(icon, label, tint = (if (strong) p.onFill else p.ink).copy(alpha = if (enabled) 1f else 0.5f))
    }
}

/** Deleting cannot be undone here: it asks once more in the same place. */
@Composable
fun DeleteAction(name: String, enabled: Boolean, onConfirm: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    if (!asking) return Action(tr("Eliminar"), Modifier.testTag("delete"), Look.Danger, enabled) { asking = true }
    Action(tr("Sí, eliminar {name}", "name" to name), Modifier.testTag("delete-yes"), Look.Danger, enabled, onConfirm)
    Action(tr("No"), look = Look.Quiet) { asking = false }
}

/** What was left behind, folded under how many there are. */
@Composable
fun Fold(show: String, hide: String, open: Boolean, onChange: (Boolean) -> Unit) =
    Action(if (open) hide else show, Modifier.padding(start = 10.dp, top = 20.dp), Look.Quiet) { onChange(!open) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Buttons(content: @Composable () -> Unit) =
    FlowRow(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { content() }
