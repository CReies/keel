package io.creies.keel.look.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.core.design.charts.Dot
import io.creies.keel.core.design.charts.dashOf
import io.creies.keel.core.design.charts.dotColumn
import io.creies.keel.core.design.charts.dots
import io.creies.keel.core.design.charts.grid
import io.creies.keel.core.design.charts.paneOf
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.effects.glowRect
import io.creies.keel.core.design.effects.glowing
import io.creies.keel.core.design.effects.halo
import io.creies.keel.core.design.effects.haloAlpha
import io.creies.keel.core.design.effects.miniature
import io.creies.keel.core.design.effects.rememberScenery
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.Colors
import io.creies.keel.core.design.theme.KeelTheme
import io.creies.keel.core.design.theme.Scene
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.Theme
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove
import io.creies.keel.core.design.theme.leading
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr

private val BARS = listOf(0.38f, 0.64f, 0.46f, 0.82f, 0.58f, 1f)
private val LINE = listOf(0.83f, 0.63f, 0.71f, 0.38f, 0.46f, 0.13f)

/** A little of everything a theme changes, with made-up amounts. */
@Composable
fun MiniScreen(theme: Theme, colors: Colors, dark: Boolean, scene: Scene?, modifier: Modifier = Modifier) = KeelTheme(theme, colors, dark) {
    val scenery = rememberScenery(theme, colors, dark, scene, clock = null)
    val p = palette
    val f = finish
    val track = groove
    val inDots = f.chart.kind == ChartKind.Dots
    val light = chartLight
    val small = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp)
    Column(
        modifier.fillMaxWidth().clip(f.card).background(p.paper).grid().miniature(scenery).border(1.dp, p.rule, f.card).padding(12.dp).clearAndSetSemantics {},
        Arrangement.spacedBy(6.dp),
    ) {
        Text(tr("Tengo"), color = p.muted, style = small)
        Text("$ 2.480.000", color = p.ink, style = small.copy(fontSize = 17.sp, fontWeight = Strong).leading(), maxLines = 1, softWrap = false)
        Column(Modifier.fillMaxWidth().card(if (f.cards == Cards.Lit) 1 else 0).padding(8.dp), Arrangement.spacedBy(8.dp)) {
            Canvas(Modifier.fillMaxWidth().height(32.dp)) {
                val gap = 3.dp.toPx()
                val width = (size.width - gap * (BARS.size - 1)) / BARS.size
                BARS.forEachIndexed { i, part ->
                    val color = if (i % 2 == 0) p.income else p.spend
                    if (inDots) return@forEachIndexed dotColumn(i * (width + gap) + width / 2, size.height, size.height * (1 - part), 5.dp.toPx(), color, if (i % 2 == 0) Dot.Ring else Dot.Solid)
                    val round = CornerRadius(minOf(f.chart.corner.toPx(), width / 2))
                    val at = Offset(i * (width + gap), size.height * (1 - part))
                    val tall = Size(width, size.height * part)
                    val line = 1.5.dp.toPx()
                    fun outline() = drawRoundRect(color, Offset(at.x + line / 2, at.y + line / 2), Size(tall.width - line, tall.height - line), round, Stroke(line))
                    if (light > 0) glowRect(color, at, tall, round.x, light)
                    if (light > 0 && i % 2 == 0) return@forEachIndexed outline()
                    if (f.chart.kind != ChartKind.Glass) return@forEachIndexed drawRoundRect(color, at, tall, round)
                    drawRoundRect(paneOf(color, at.y, size.height), at, tall, round)
                    outline()
                }
            }
            Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                val path = Path()
                LINE.forEachIndexed { i, part ->
                    val x = size.width * i / (LINE.size - 1)
                    if (i == 0) path.moveTo(x, size.height * part) else path.lineTo(x, size.height * part)
                }
                if (light > 0) glowing(light) { wider, alpha -> drawPath(path, p.chart(), alpha, Stroke(f.chart.stroke.toPx() * wider * 0.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                drawPath(path, p.chart(), style = Stroke(f.chart.stroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dashOf(f.chart)))
            }
            Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                if (inDots) return@Canvas dots(0.62f, p.chart(), track)
                val round = CornerRadius(size.height / 2)
                drawRoundRect(track, cornerRadius = round)
                drawRoundRect(p.chart(), size = Size(size.width * 0.62f, size.height), cornerRadius = round)
            }
        }
        Box(Modifier.halo(p.fill.copy(alpha = haloAlpha), f.glow * 0.4f, f.corners.button).clip(f.button).background(p.fill).padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text(tr("Registrar"), color = p.onFill, style = small, fontWeight = Strong)
        }
    }
}
