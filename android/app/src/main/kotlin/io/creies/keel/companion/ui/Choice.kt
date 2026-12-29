package io.creies.keel.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.creies.keel.companion.domain.Frame
import io.creies.keel.companion.domain.LONGEST_NAME
import io.creies.keel.companion.domain.NOBODY
import io.creies.keel.companion.domain.OwnPet
import io.creies.keel.companion.domain.chosen
import io.creies.keel.companion.domain.company
import io.creies.keel.companion.domain.isUnlocked
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Part
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr
import io.creies.keel.session.LocalSession

private const val IN_A_ROW = 3

/** As tall as one with its picture, in `dp`. */
private const val TILE = 94

@Composable
private fun Candidate(name: String, isOn: Boolean, tag: String, modifier: Modifier, onChoose: () -> Unit, picture: @Composable () -> Unit = {}) {
    val shape = finish.control
    Column(
        modifier.clip(shape).background(if (isOn) palette.track else Color.Transparent).border(if (isOn) 2.dp else 1.dp, if (isOn) palette.ink else palette.border, shape)
            .selectable(isOn, role = Role.RadioButton, onClick = onChoose).testTag(tag).heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 10.dp),
        Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        picture()
        Text(name, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    }
}

/** One more, that is not there yet. */
@Composable
internal fun AddTile(name: String, modifier: Modifier, isEnabled: Boolean, onClick: () -> Unit, picture: @Composable () -> Unit) {
    val shape = finish.control
    Column(
        modifier.clip(shape).border(1.dp, palette.border, shape).clickable(isEnabled, role = Role.Button, onClick = onClick).heightIn(min = TILE.dp).padding(horizontal = 4.dp, vertical = 10.dp),
        Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        picture()
        Text(name, color = if (isEnabled) palette.ink else palette.muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Who and how it is called. Both can be left out. */
@Composable
private fun CompanyFields(
    name: String, onName: (String) -> Unit, chosen: String, onChoose: (String) -> Unit, withNobody: Boolean,
    more: (@Composable (Modifier) -> Unit)? = null, about: @Composable (OwnPet) -> Unit = {},
) {
    val friends = friends()
    val tiles: List<@Composable (Modifier) -> Unit> = friends.map { friend ->
        { place: Modifier ->
            val isOn = friend.id == chosen
            Candidate(friend.label, isOn, "pet-${friend.id}", place, { onChoose(friend.id) }) { Mini(friend, if (isOn) Frame.Happy else Frame.Sit0) }
        }
    }
    Column(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(10.dp)) {
        (tiles + listOfNotNull(more)).chunked(IN_A_ROW).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                row.forEach { it(Modifier.weight(1f)) }
                repeat(IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (withNobody) Candidate(tr("Ninguna"), chosen == NOBODY, "pet-$NOBODY", Modifier.fillMaxWidth(), { onChoose(NOBODY) })
    }
    (friends.find { it.id == chosen } as? OwnPet)?.let { about(it) }
    TextEntry(
        tr("Nombre"), name, onName, "banker-name", help = tr("Déjalo vacío para que siga siendo «Banker»."), limit = LONGEST_NAME,
        keyboard = KeyboardOptions(KeyboardCapitalization.Words),
    )
}

/** Asked once, on entering the Banker. Closing it is also an answer: later it is in the settings. */
@Composable
internal fun FirstTime(onAnswer: (name: String, pet: String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var pet by rememberSaveable { mutableStateOf(NOBODY) }
    AlertDialog(
        onDismissRequest = { onAnswer("", null) },
        // It is another window: what the app says of its tags does not reach it.
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(tr("¿Quién te acompaña?")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) { CompanyFields(name, { name = it }, pet, { pet = it }, withNobody = false) }
        },
        confirmButton = { Action(tr("Guardar"), Modifier.testTag("save-company"), Look.Strong) { onAnswer(name, pet.takeIf { it != NOBODY }) } },
        dismissButton = { Action(tr("Ahora no"), look = Look.Quiet) { onAnswer("", null) } },
    )
}

/** In the settings, for whoever already found it. */
@Composable
fun CompanySettings() {
    val session = LocalSession.current
    val look by session.wardrobe.look.collectAsState()
    val out by session.device.companionOut.collectAsState()
    if (!look.isUnlocked) return
    val company = look.company
    // What arrives from another device is seen here too.
    var name by rememberSaveable(company.name) { mutableStateOf(company.name.orEmpty()) }
    var pet by rememberSaveable(company.pet) { mutableStateOf(company.pet ?: NOBODY) }
    val model = ownPetsModel()
    val shown by model.shown.collectAsState()
    // One of their own may be gone.
    val here = pet.takeIf { id -> friends().any { it.id == id } } ?: NOBODY
    Part(tr("Nombre y mascota")) {
        CompanyFields(name, { name = it }, here, { pet = it }, withNobody = true, more = { AddOwn(model, it) }) { AboutOwn(it, model) }
        Action(tr("Guardar"), Modifier.testTag("save-company"), Look.Strong) {
            session.dresser.change(chosen(name, here.takeIf { it != NOBODY }))
            session.notices.say(tr("Guardado"))
        }
        if (company.pet != null && here != NOBODY) Check(tr("Que ande por la pantalla en este celular"), out, Modifier.testTag("companion-out")) { session.device.setCompanionOut(it) }
    }
    shown?.let { PetDialog(it, model) }
}
