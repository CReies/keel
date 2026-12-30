package io.creies.keel.companion.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.creies.keel.companion.domain.Frame
import io.creies.keel.companion.domain.OwnPet
import io.creies.keel.companion.domain.label
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing
import io.creies.keel.session.form.rememberSaving

private const val IN_A_ROW = 3

/** Next to the ones of Keel: whoever has a drawing brings theirs. */
@Composable
internal fun AddOwn(model: OwnPetsModel, modifier: Modifier) {
    val content = LocalContext.current.contentResolver
    val connection by LocalSession.current.connection.state.collectAsState()
    val doing = rememberDoing()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) doing.run { model.choose { content.openInputStream(uri) } }
    }
    // Android does not know the type of a plugin.
    AddTile(if (doing.busy) tr("Leyendo…") else tr("Agregar una tuya"), modifier.testTag("add-pet"), isEnabled = connection.online && !doing.busy, { picker.launch(arrayOf("*/*")) }) {
        Icon(Pictures.Plus, null)
    }
}

/** What is known of one that the person brought, and how to take it away. */
@Composable
internal fun AboutOwn(pet: OwnPet, model: OwnPetsModel) {
    var sure by remember(pet.id) { mutableStateOf(false) }
    val doing = rememberDoing()
    Muted(tr("{aboutOf} Solo la ves tú.", "aboutOf" to pet.about()))
    Action(if (sure) tr("Sí, quitar {name}", "name" to pet.label) else tr("Quitar {hostOf}", "hostOf" to pet.label), Modifier.testTag("remove-pet"), Look.Quiet, !doing.busy) {
        if (sure) doing.run { model.remove(pet) } else sure = true
    }
}

/** It is seen walking before it is kept. */
@Composable
internal fun PetDialog(chosen: ChosenPet, model: OwnPetsModel) {
    val saving = rememberSaving()
    val (pet, replaces) = chosen.preview
    val verb = if (replaces == null) tr("Agregar") else tr("Reemplazar")
    AlertDialog(
        onDismissRequest = model::close,
        // It is another window: what the app says of its tags does not reach it.
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(tr("Agregar mascota")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Stroll(pet)
                Text(pet.label, fontWeight = Strong)
                Muted(
                    listOfNotNull(
                        pet.about(), tr("De un archivo tuyo, hecho por {author}.", "author" to pet.author),
                        replaces?.let { tr("Reemplaza la versión {replaces} que ya tienes.", "replaces" to it) },
                    ).joinToString(" "),
                )
                Text(tr("Trae {length} cuadros", "length" to pet.frames.size), fontWeight = Strong)
                Drawn(pet)
                if (pet.frames.size < Frame.entries.size) Muted(tr("Lo que falta, como correr o saltar, lo hace Keel con estos."))
                Text(tr("Solo la ves tú. Es un dibujo: no trae código."))
                saving.error?.let { Problem(it) }
            }
        },
        confirmButton = {
            Action(if (saving.busy) tr("Agregando…") else verb, Modifier.testTag("pet-yes"), Look.Strong, !saving.busy) { saving.save(isReady = true, then = model::close) { model.add(chosen) } }
        },
        dismissButton = { Action(tr("Cancelar"), look = Look.Quiet, onClick = model::close) },
    )
}

@Composable
private fun Drawn(pet: OwnPet) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    pet.drawn.chunked(IN_A_ROW).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            row.forEach { frame ->
                Column(Modifier.weight(1f).border(1.dp, palette.border, finish.control).padding(vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    Mini(pet, frame)
                    Text(frame.label, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                }
            }
            repeat(IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
