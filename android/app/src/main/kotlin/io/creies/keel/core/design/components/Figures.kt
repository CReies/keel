package io.creies.keel.core.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.core.design.effects.Corner
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.effects.scenery
import io.creies.keel.core.design.effects.turningOn
import io.creies.keel.core.design.theme.Figures
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.leading
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.format
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.language.plural
import io.creies.keel.core.language.tr

val LocalHidden = staticCompositionLocalOf { false }

@Composable
fun Amount(cents: Long, currency: Currency, modifier: Modifier = Modifier, signed: Boolean = false, style: TextStyle = MaterialTheme.typography.bodyLarge, color: Color = palette.ink) {
    if (LocalHidden.current) {
        Text("•••••", modifier.semantics { contentDescription = tr("Monto oculto") }, color, style = style, maxLines = 1)
    } else {
        Text(format(cents, currency, signed), modifier, color, style = style, maxLines = 1, softWrap = false)
    }
}

/** Leading figure. It shrinks to fit whole: an amount is never clipped. */
@Composable
fun BigFigure(cents: Long, currency: Currency, modifier: Modifier = Modifier, /** The first of its page, with what there is next to it. */ first: Boolean = true) {
    if (first && scenery?.scene?.corner == true) return Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BigFigure(cents, currency, Modifier.weight(1f), first = false)
        Corner()
    }
    val hidden = LocalHidden.current
    val assembled = if (finish.figures == Figures.Dots) rememberDrawing("figure") else null
    BasicText(
        text = if (hidden) "•••••" else format(rolling(cents), currency),
        modifier = modifier.turningOn().fillMaxWidth().semantics { if (hidden) contentDescription = tr("Monto oculto") },
        style = MaterialTheme.typography.displayLarge.copy(color = palette.ink).leading(assembled?.invoke() ?: 1f),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 44.sp, stepSize = 1.sp),
    )
}

/** For the middle of a sentence. */
@Composable
fun said(cents: Long, currency: Currency) = if (LocalHidden.current) tr("monto oculto") else format(cents, currency)

/** How many of something. It says as much as an amount. */
@Composable
fun saidUnits(count: String) = if (LocalHidden.current) tr("unidades ocultas") else "${formatDecimal(count)} ${plural(if (count == "1") 1 else 2, "unidad", "unidades")}"
