package io.creies.keel.look.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.effects.dissolve
import io.creies.keel.core.design.theme.Colors
import io.creies.keel.core.design.theme.SUGGESTIONS
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.isDark
import io.creies.keel.core.design.theme.looksLikeAlert
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.design.theme.sceneOf
import io.creies.keel.core.design.theme.wasAdjusted
import io.creies.keel.core.format.newId
import io.creies.keel.core.language.tr
import io.creies.keel.look.domain.ACTIVE
import io.creies.keel.look.domain.LookPiece
import io.creies.keel.look.domain.MAX_MINE
import io.creies.keel.look.domain.isAdorned
import io.creies.keel.look.domain.outfits
import io.creies.keel.look.domain.piece
import io.creies.keel.look.domain.worn
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import kotlinx.coroutines.launch

/** Everything is tried here first: nothing changes in Keel until it is used or saved. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditLookScreen(place: Place.EditLook) {
    val model = lookModel()
    val navigator = LocalNavigator.current
    val haptic = LocalHapticFeedback.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val look by model.state.collectAsState()
    // As it was when it was opened: another device may change it, or remove it, meanwhile.
    val outfit = remember { look.outfits.let { all -> all.find { it.id == place.id } ?: all.first() } }
    var accent by rememberSaveable { mutableStateOf(outfit.colors.accent) }
    var paper by rememberSaveable { mutableStateOf(outfit.colors.paper) }
    var chart by rememberSaveable { mutableStateOf(outfit.colors.chart) }
    var name by rememberSaveable { mutableStateOf(outfit.name) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var mine by rememberSaveable { mutableStateOf("") }
    val dark = isDark
    val theme = outfit.theme
    val own = if (dark) theme.dark else theme.light
    val colors = Colors(accent, paper, chart)
    val p = remember(colors, dark) { theme.palette(colors, dark) }
    val scene = remember(look) { sceneOf(theme, look.isAdorned, null) }
    val isWorn = remember(look) { look.worn.id == outfit.id }
    val changed = colors != outfit.colors || (outfit.mine && name.trim() != outfit.name)
    val isPlain = colors == Colors()
    val time = finish.time(280)

    fun apply(changes: Map<String, LookPiece?>, said: String? = null, undo: Map<String, LookPiece?>? = null) {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch {
            activity?.window?.dissolve(time)
            model.change(changes)
            navigator.back()
            if (said != null) model.announce(said, undo)
        }
    }

    fun save() {
        if (naming) {
            if (mine.isBlank()) return
            val id = newId()
            return apply(mapOf(id to colors.piece(theme.id, mine.trim()), ACTIVE to LookPiece(id)), tr("«{name}» quedó en tus temas", "name" to mine.trim()))
        }
        if (outfit.mine && name.isBlank()) return
        if (isWorn && !changed) return navigator.back()
        apply(buildMap {
            if (changed) put(outfit.id, colors.piece(theme.id, name.trim().takeIf { outfit.mine }))
            if (!isWorn) put(ACTIVE, LookPiece(outfit.id))
        })
    }

    fun remove() {
        val before = buildMap {
            put(outfit.id, outfit.colors.piece(theme.id, outfit.name))
            if (isWorn) put(ACTIVE, LookPiece(outfit.id))
        }
        apply(buildMap {
            put(outfit.id, null)
            if (isWorn) put(ACTIVE, LookPiece(theme.id))
        }, tr("Eliminaste «{name}»", "name" to outfit.name), before)
    }

    fun adjusted(chosen: String?, used: androidx.compose.ui.graphics.Color) =
        if (wasAdjusted(chosen, used)) tr("Lo ajustamos para que se lea bien en modo {name}.", "name" to if (dark) tr("oscuro") else tr("claro")) else null

    val tooAlike = if (accent != null && p.looksLikeAlert()) tr("Se parece al rojo de las alertas. Puedes usarlo, pero será más difícil distinguirlas.") else null
    FormPage(
        outfit.name, if (naming) tr("Guardar y usar") else if (!isWorn) tr("Usar este tema") else if (changed) tr("Guardar") else tr("Listo"),
        onBack = navigator::back, onSave = ::save, saving = false, error = null,
        // What is being changed is below: this stays in sight.
        above = {
            if (!WindowInsets.isImeVisible) Row(Modifier.padding(horizontal = Edge, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                listOf(false to tr("Claro"), true to tr("Oscuro")).forEach { (night, label) ->
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        MiniScreen(theme, colors, night, scene)
                        Muted(label)
                    }
                }
            }
        },
    ) {
        if (theme.season != null && scene != null) Text(tr("Cambia sola con la fecha: ahora es {value}.", "value" to tr(scene.label)), Modifier.testTag("season-now"))
        if (outfit.mine) TextEntry(tr("Nombre"), name, { name = it }, "look-name", error = if (name.isBlank()) tr("Ponle un nombre.") else null, limit = 40)
        ColorChoice(tr("Acento"), "accent", accent, own.accent, p.accent, SUGGESTIONS.accent, listOfNotNull(adjusted(accent, p.accent), tooAlike).joinToString(" ")) { accent = it }
        ColorChoice(tr("Fondo"), "paper", paper, own.paper, p.paper, SUGGESTIONS.paper, adjusted(paper, p.paper).orEmpty()) { paper = it }
        ColorChoice(tr("Gráficos"), "chart", chart, own.accent, p.chart(), SUGGESTIONS.chart, if (p.hasOwnChart) adjusted(chart, p.bar).orEmpty() else "") { chart = it }
        Muted(tr("Los colores de ingresos, gastos y alertas no cambian, para que siempre digan lo mismo."))
        if (naming) TextEntry(tr("Nombre del tema"), mine, { mine = it }, "new-look-name", placeholder = tr("Mi tema"), limit = 40)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (naming) Action(tr("Cancelar"), Modifier.testTag("stop-naming")) { naming = false }
            else {
                if (!isPlain && look.outfits.count { it.mine } < MAX_MINE) Action(if (outfit.mine) tr("Guardar como otro") else tr("Guardar como tema mío"), Modifier.testTag("save-as")) { naming = true }
                if (!isPlain) Action(tr("Restablecer"), Modifier.testTag("reset-look")) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    accent = null
                    paper = null
                    chart = null
                }
                if (outfit.mine) Action(tr("Eliminar"), Modifier.testTag("delete-look"), Look.Danger, onClick = ::remove)
            }
        }
    }
}
