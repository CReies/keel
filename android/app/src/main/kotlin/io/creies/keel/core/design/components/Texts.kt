package io.creies.keel.core.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.core.design.effects.titleColor
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.Medium
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette

/** The margin of every screen. */
val Edge = 20.dp

/** The title of a screen, with a way back if it hangs from another. */
@Composable
fun Header(title: String, onBack: (() -> Unit)? = null, close: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = if (onBack == null) Edge else 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconAction(if (close) Icons.Close else Icons.Back, if (close) "Cerrar" else "Volver", onClick = onBack)
        Text(title, Modifier.weight(1f).padding(vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, maxLines = 2)
        actions()
    }
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, titleColor, style = MaterialTheme.typography.titleLarge)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) = Text(text, modifier, palette.muted, style = MaterialTheme.typography.bodyMedium)

/** Where its red is also the accent, a mark goes with it. */
@Composable
fun Problem(text: String, modifier: Modifier = Modifier) {
    val red = palette.alert
    val marked = if (finish.chart.kind != ChartKind.Dots) modifier
    else modifier.drawBehind { drawCircle(red, 4.dp.toPx(), Offset(4.dp.toPx(), 10.5.sp.toPx())) }.padding(start = 14.dp)
    Text(text, marked, red, style = MaterialTheme.typography.bodyMedium, fontWeight = Medium)
}

@Composable
fun Rule(color: Color = palette.rule, thickness: Dp = 1.dp) = HorizontalDivider(thickness = thickness, color = color)

@Composable
fun Loading(modifier: Modifier = Modifier) = Muted("Cargando…", modifier.padding(Edge))

@Composable
fun Empty(text: String, modifier: Modifier = Modifier, action: String? = null, look: Look = Look.Plain, onClick: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 28.dp), Arrangement.spacedBy(16.dp)) {
        Text(text)
        if (action != null) Action(action, look = look, onClick = onClick)
    }
}
