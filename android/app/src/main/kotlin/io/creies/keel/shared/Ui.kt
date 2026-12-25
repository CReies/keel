@file:OptIn(ExperimentalMaterial3Api::class)

package io.creies.keel.shared

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.format
import io.creies.keel.core.format.formatInput
import io.creies.keel.core.format.parsePasted
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import java.time.LocalDate

val LocalHidden = staticCompositionLocalOf { false }

/** The margin of every screen. */
val Edge = 20.dp

@Composable
fun Amount(cents: Long, currency: Currency, modifier: Modifier = Modifier, signed: Boolean = false, style: TextStyle = MaterialTheme.typography.bodyLarge, color: Color = palette.ink) {
    if (LocalHidden.current) {
        Text("•••••", modifier.semantics { contentDescription = "Monto oculto" }, color, style = style, maxLines = 1)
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
        modifier = modifier.turningOn().fillMaxWidth().semantics { if (hidden) contentDescription = "Monto oculto" },
        style = MaterialTheme.typography.displayLarge.copy(color = palette.ink).leading(assembled?.invoke() ?: 1f),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 44.sp, stepSize = 1.sp),
    )
}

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

/** Something on the left and an amount on the right. */
@Composable
fun LineRow(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, icon: @Composable (() -> Unit)? = null, end: @Composable () -> Unit, start: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = Edge, vertical = 9.dp),
        Arrangement.spacedBy(if (icon == null) 16.dp else 12.dp),
        Alignment.CenterVertically,
    ) {
        icon?.invoke()
        Column(Modifier.weight(1f), content = start)
        end()
    }
}

@Composable
fun Sheet(modifier: Modifier = Modifier, soft: Int = 0, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.padding(horizontal = Edge).fillMaxWidth().turningOn().card(soft).gleam()
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(16.dp),
    Arrangement.spacedBy(10.dp),
) { OnCard(soft) { content() } }

/** What goes together on the page: in the themes with cards, it has its own. Its content keeps the margin of the screen. */
@Composable
fun Block(soft: Int, modifier: Modifier = Modifier, gap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    if (finish.cards == Cards.Plain) return Column(modifier, Arrangement.spacedBy(gap), content = content)
    Column(modifier.padding(horizontal = Edge).fillMaxWidth().turningOn().card(soft).gleam().padding(vertical = 16.dp), Arrangement.spacedBy(gap)) { OnCard(soft) { content() } }
}

/** What is behind the content of a block. */
@Composable
fun blockColor(soft: Int) = if (finish.cards == Cards.Plain) palette.paper else cardColor(soft)

/** One of a list, with a line above or, in the themes with cards, in its own. */
@Composable
fun Entry(index: Int, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (finish.cards != Cards.Plain) return Column(modifier.padding(start = Edge, end = Edge, bottom = 10.dp).fillMaxWidth().card(turnOf(index))) { OnCard(turnOf(index)) { content() } }
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        content()
    }
}

/** Something to fill in, with its button always in sight. What cannot wait for a connection says so. */
@Composable
fun FormPage(title: String, save: String, onBack: () -> Unit, onSave: () -> Unit, saving: Boolean, error: String?, isIncomplete: Boolean = false, isOffline: Boolean = false, above: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Header(title, onBack = onBack, close = true)
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        above()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp), content = content)
        Rule()
        Column(Modifier.padding(horizontal = Edge, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
            if (error != null) Problem(error, Modifier.testTag("error"))
            // What is missing may be out of sight.
            else if (isIncomplete) Problem("Falta algo por completar. Está en rojo, en su campo.", Modifier.testTag("incomplete"))
            if (isOffline) Muted("Para guardar esto necesitas conexión con Keel.")
            Action(if (saving) "Guardando…" else save, Modifier.fillMaxWidth().testTag("save"), Look.Strong, !saving && !isOffline, onSave)
        }
    }
}

/** How much of something there is, from 0 to 1. The words next to it say the same. */
@Composable
fun Gauge(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp, track: Color = groove) {
    val drawn = rememberDrawing("gauge")
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(finish.time(650), easing = EaseOut), label = "gauge")
    if (finish.chart.kind == ChartKind.Dots) return Canvas(modifier.fillMaxWidth().height(height)) { dots(shown * drawn(), color, track) }
    val light = chartLight
    if (light > 0) return Canvas(modifier.fillMaxWidth().height(height)) {
        val round = size.height / 2
        val full = Size(size.width * shown * drawn(), size.height)
        drawRoundRect(track, cornerRadius = CornerRadius(round))
        glowRect(color, Offset.Zero, full, round, light)
        drawRoundRect(color, size = full, cornerRadius = CornerRadius(round))
    }
    Canvas(modifier.fillMaxWidth().height(height).clip(CircleShape)) {
        drawRect(track)
        drawRoundRect(color, size = Size(size.width * shown * drawn(), size.height), cornerRadius = CornerRadius(size.height / 2))
    }
}

/** The same as a gauge, around a drawing. */
@Composable
fun Ring(fraction: Float, color: Color, modifier: Modifier = Modifier, size: Dp = 46.dp, content: @Composable () -> Unit) {
    val drawn = rememberDrawing("ring")
    val track = groove
    val inDots = finish.chart.kind == ChartKind.Dots
    val light = chartLight
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(finish.time(650), easing = EaseOut), label = "ring")
    Box(modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (inDots) return@Canvas dotRing(shown * drawn(), color, track)
            val line = this.size.minDimension * 0.09f
            val box = Size(this.size.width - line, this.size.height - line)
            val start = Offset(line / 2, line / 2)
            drawArc(track, 0f, 360f, false, start, box, style = Stroke(line))
            if (shown > 0 && light > 0) glowing(light) { wider, alpha -> drawArc(color, -90f, 360f * shown * drawn(), false, start, box, alpha, Stroke(line * wider * 0.7f, cap = StrokeCap.Round)) }
            if (shown > 0) drawArc(color, -90f, 360f * shown * drawn(), false, start, box, style = Stroke(line, cap = StrokeCap.Round))
        }
        content()
    }
}

/** What each part takes of the whole, one next to the other. What is left has no color. */
@Composable
fun Portions(parts: List<Pair<Long, Tone>>, whole: Long, modifier: Modifier = Modifier) {
    if (whole <= 0) return
    val drawn = rememberDrawing("portions")
    val track = groove
    if (finish.chart.kind == ChartKind.Dots) return Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val ends = parts.runningFold(0L) { all, (cents, _) -> all + cents }.drop(1)
        dots { i, count ->
            val at = (i + 0.5) / count
            parts.getOrNull(ends.indexOfFirst { at < it.toDouble() / whole }.takeIf { at < drawn() } ?: -1)?.second ?: Tone(track)
        }
    }
    Canvas(modifier.fillMaxWidth().height(14.dp).clip(CircleShape)) {
        drawRect(track)
        var x = 0f
        parts.forEach { (cents, tone) ->
            val wide = (size.width * (cents.toDouble() / whole)).toFloat() * drawn()
            drawRect(tone.color, Offset(x, 0f), Size((wide - 2.dp.toPx()).coerceAtLeast(2f), size.height))
            x += wide
        }
    }
}

/** Deleting cannot be undone here: it asks once more in the same place. */
@Composable
fun DeleteAction(name: String, enabled: Boolean, onConfirm: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    if (!asking) return Action("Eliminar", Modifier.testTag("delete"), Look.Danger, enabled) { asking = true }
    Action("Sí, eliminar $name", Modifier.testTag("delete-yes"), Look.Danger, enabled, onConfirm)
    Action("No", look = Look.Quiet) { asking = false }
}

/** What was left behind, folded under how many there are. */
@Composable
fun Fold(name: String, count: Int, open: Boolean, onChange: (Boolean) -> Unit) =
    Action("${if (open) "Ocultar" else "Ver"} $name ($count)", Modifier.padding(start = 10.dp, top = 20.dp), Look.Quiet) { onChange(!open) }

/** For the middle of a sentence. */
@Composable
fun said(cents: Long, currency: Currency) = if (LocalHidden.current) "monto oculto" else format(cents, currency)

@Composable
fun Loading(modifier: Modifier = Modifier) = Muted("Cargando…", modifier.padding(Edge))

@Composable
fun Empty(text: String, modifier: Modifier = Modifier, action: String? = null, look: Look = Look.Plain, onClick: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 28.dp), Arrangement.spacedBy(16.dp)) {
        Text(text)
        if (action != null) Action(action, look = look, onClick = onClick)
    }
}

/** A label, what it names and, under it, its error or its help. */
@Composable
fun Labelled(label: String?, modifier: Modifier = Modifier, help: String? = null, error: String? = null, content: @Composable () -> Unit) {
    Column(modifier, Arrangement.spacedBy(5.dp)) {
        if (label != null) Muted(label)
        content()
        if (error != null) Problem(error) else if (help != null) Muted(help)
    }
}

@Composable
private fun Modifier.boxed(focused: Boolean, error: Boolean, minHeight: Dp = 50.dp): Modifier {
    val p = palette
    val strong = focused || error
    val light = if (focused && !error) Modifier.halo(p.accent.copy(alpha = haloAlpha), finish.glow * 0.7f, finish.corners.control) else Modifier
    return fillMaxWidth().heightIn(min = minHeight).then(light).clip(finish.control).background(p.sheet.copy(alpha = finish.surface))
        .border(if (strong) 2.dp else finish.border, if (error) p.alert else if (focused) p.accent else p.border, finish.control)
        .padding(horizontal = if (finish.corners.control > 12.dp) 16.dp else 12.dp, vertical = 10.dp)
}

@Composable
fun TextEntry(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    help: String? = null,
    error: String? = null,
    placeholder: String = "",
    lines: Int = 1,
    grows: Int = if (lines == 1) 1 else 10,
    showsLabel: Boolean = true,
    limit: Int = 200,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    look: VisualTransformation = VisualTransformation.None,
    fill: ContentType? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Labelled(label.takeIf { showsLabel }, modifier, help, error) {
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(limit)) },
            modifier = Modifier.boxed(focused, error != null).testTag(tag).semantics {
                contentDescription = label
                if (error != null) error(error)
                if (fill != null) contentType = fill
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
            keyboardOptions = keyboard,
            keyboardActions = actions,
            singleLine = grows == 1,
            minLines = lines,
            maxLines = grows,
            visualTransformation = look,
            interactionSource = source,
            cursorBrush = SolidColor(palette.accent),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Crossfade(placeholder, animationSpec = tween(400), label = "placeholder") { Text(it, color = palette.muted) }; inner() } },
        )
    }
}

/** An amount that groups its thousands while it is typed. The cursor is kept by counting from the end. */
@Composable
fun AmountEntry(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    field: Modifier = Modifier,
    help: String? = null,
    error: String? = null,
    signed: Boolean = false,
    large: Boolean = false,
    places: Int = 2,
    actions: KeyboardActions = KeyboardActions.Default,
) {
    var state by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (state.text != value) state = TextFieldValue(value, TextRange(value.length))
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val base = if (large) MaterialTheme.typography.displayLarge.copy(fontSize = 38.sp).leading() else MaterialTheme.typography.bodyLarge
    Labelled(label, modifier, help, error) {
        BasicTextField(
            value = state,
            onValueChange = { next ->
                val typed = next.text
                val cursor = next.selection.end
                val text = when {
                    typed == state.text -> typed
                    // Some keyboards only offer the point as decimal separator.
                    typed.length == state.text.length + 1 && cursor > 0 && typed[cursor - 1] == '.' -> typed.replaceRange(cursor - 1, cursor, ",")
                    typed.length > state.text.length + 1 -> parsePasted(typed, places)
                    else -> typed
                }
                val tidy = formatInput(text, signed, places)
                val place = if (tidy == typed) next.selection else TextRange((tidy.length - (typed.length - cursor)).coerceIn(0, tidy.length))
                state = TextFieldValue(tidy, place)
                if (tidy != value) onChange(tidy)
            },
            modifier = field.boxed(focused, error != null, if (large) 68.dp else 50.dp).testTag(tag).semantics {
                contentDescription = label
                if (error != null) error(error)
            },
            textStyle = base.copy(color = palette.ink),
            keyboardOptions = KeyboardOptions(keyboardType = if (signed) KeyboardType.Text else KeyboardType.Decimal),
            keyboardActions = actions,
            singleLine = true,
            interactionSource = source,
            cursorBrush = SolidColor(palette.accent),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Text("0", style = base, color = palette.muted); inner() } },
        )
    }
}

/** An option of a list. The indented ones belong to the one above. */
data class Option<out T>(val value: T, val name: String, val indent: Boolean = false)

@Composable
fun <T> Pick(label: String, options: List<Option<T>>, chosen: T, onPick: (T) -> Unit, tag: String, modifier: Modifier = Modifier, help: String? = null, error: String? = null, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    val name = options.firstOrNull { it.value == chosen }?.name.orEmpty()
    Labelled(label, modifier, help, error) {
        Box {
            Row(
                Modifier.clip(finish.control).clickable(enabled, onClickLabel = "Elegir", role = Role.DropdownList) { open = true }
                    .boxed(open, error != null).testTag(tag).semantics { contentDescription = "$label: $name" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, Modifier.weight(1f), color = if (enabled) palette.ink else palette.muted, maxLines = 2)
                Icon(Icons.Down, null, tint = palette.muted)
            }
            DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp), containerColor = palette.sheet) {
                options.forEach { o ->
                    DropdownMenuItem(
                        text = { Text(o.name, fontWeight = if (o.value == chosen) Strong else FontWeight.Normal, style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            open = false
                            onPick(o.value)
                        },
                        trailingIcon = if (o.value == chosen) ({ Icon(Icons.Check, "Elegida") }) else null,
                        contentPadding = PaddingValues(start = if (o.indent) 32.dp else 14.dp, end = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun <T> Segment(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val f = finish
    val glass = f.controls == Controls.Glass
    val soft = f.controls == Controls.Soft || glass
    // The rounder ones have the chosen option as another piece inside.
    val inside = if (f.cards == Cards.Plain) RectangleShape else if (soft) RoundedCornerShape((f.corners.segment - 4.dp).coerceAtLeast(0.dp)) else f.segment
    val around = if (glass) Modifier.background(p.sheet.copy(alpha = f.surface)).border(1.dp, shine, f.segment).padding(4.dp) else if (soft) Modifier.background(p.track).padding(4.dp) else Modifier.border(f.border, p.border, f.segment)
    Row(modifier.fillMaxWidth().clip(f.segment).then(around).selectableGroup()) {
        options.forEach { (value, name) ->
            val on = value == chosen
            Box(
                Modifier.weight(if (name.length > 10) 1.4f else 1f).clip(inside).background(if (on) chosenColor else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onChoose(value) }.heightIn(min = if (soft) 44.dp else 48.dp).padding(horizontal = 4.dp),
                Alignment.Center,
            ) { Text(name, color = if (on) onChosen else p.ink, fontWeight = if (on) Strong else FontWeight.Normal, maxLines = 1) }
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, /** Its color, in the theme that has them. */ soft: Int? = null, onClick: () -> Unit) {
    val p = palette
    val f = finish
    val isSoft = f.controls == Controls.Soft
    val edge = if (on) chosenColor else if (f.controls == Controls.Glass) shine else if (f.cards == Cards.Lit && soft != null) edgeOf(soft) else p.border
    val back = if (on) chosenColor else if (f.controls == Controls.Glass) p.sheet.copy(alpha = f.surface) else if (!isSoft) Color.Transparent else if (soft != null) cardColor(soft) else p.track
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.springy(source).clip(f.chip).background(back).then(if (isSoft) Modifier else Modifier.border(f.border, edge, f.chip))
            .toggleable(on, source, LocalIndication.current, role = Role.Checkbox) { onClick() }.heightIn(min = 48.dp).padding(horizontal = 15.dp),
        Alignment.Center,
    ) { Text(text, color = if (on) onChosen else p.ink) }
}

@Composable
fun Check(text: String, on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth().clip(finish.control).toggleable(on, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, null)
        Spacer(Modifier.width(12.dp))
        Text(text, Modifier.weight(1f))
    }
}

private const val DAY_MILLIS = 86_400_000L

private data class Until(val last: String?) : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long) = last == null || utcTimeMillis <= LocalDate.parse(last).toEpochDay() * DAY_MILLIS
}

/** With `onClear` the date can be left empty. `last` is the last one that can be chosen. */
@Composable
fun DateEntry(label: String, value: String?, onChange: (String) -> Unit, tag: String, modifier: Modifier = Modifier, help: String? = null, error: String? = null, last: String? = null, onClear: (() -> Unit)? = null) {
    var open by rememberSaveable { mutableStateOf(false) }
    val name = value?.let { if (it == today()) "Hoy, ${shortDate(it)}" else shortDate(it) } ?: "Sin elegir"
    Labelled(label, modifier, help, error) {
        Box(
            Modifier.clip(finish.control).clickable(onClickLabel = "Elegir", role = Role.Button) { open = true }.boxed(open, error != null).testTag(tag)
                .semantics { contentDescription = "$label: $name" },
            Alignment.CenterStart,
        ) { Text(name, color = if (value == null) palette.muted else palette.ink, maxLines = 1) }
    }
    if (!open) return
    val state = rememberDatePickerState(LocalDate.parse(value ?: today()).toEpochDay() * DAY_MILLIS, yearRange = 1990..2100, selectableDates = Until(last))
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            Action("Elegir", look = Look.Strong) {
                state.selectedDateMillis?.let { onChange(LocalDate.ofEpochDay(it / DAY_MILLIS).toString()) }
                open = false
            }
        },
        dismissButton = {
            if (onClear != null && value != null) {
                Action("Quitar", look = Look.Quiet) {
                    onClear()
                    open = false
                }
            }
            Action("Cancelar", look = Look.Quiet) { open = false }
        },
    ) { DatePicker(state, title = null, showModeToggle = false) }
}
