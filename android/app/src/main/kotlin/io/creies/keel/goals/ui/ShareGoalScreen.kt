package io.creies.keel.goals.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Labelled
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.goals.domain.ShareDraft
import io.creies.keel.goals.domain.draftOf
import io.creies.keel.goals.domain.readShare
import io.creies.keel.goals.domain.readShares
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

private val DRAFTS = MapSerializer(String.serializer(), ShareDraft.serializer())

@Composable
fun ShareGoalScreen(place: Place.ShareGoal) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val g = goalOf(place.id, "Dinero del objetivo") ?: return
    val list by session.plans.goals.collectAsState()
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val accounts = list?.accounts.orEmpty().filter { it.currency == g.currency }
    var drafts by rememberSaveable(stateSaver = jsonSaver(DRAFTS)) { mutableStateOf(accounts.associate { a -> a.accountId to draftOf(g.places.find { it.accountId == a.accountId }?.share) }) }
    val shares = remember(drafts) { readShares(drafts) }
    FormPage(
        "Dinero del objetivo", "Guardar reparto", navigator::back,
        {
            saving.save(shares != null, { navigator.leave(place) }) {
                session.plans.saw(session.client.goals.shareGoal(g, shares!!))
                session.notices.say("Reparto guardado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && shares == null, isOffline = !connection.online,
    ) {
        Muted("El dinero se queda en su cuenta. Con un porcentaje, el objetivo crece con ella.")
        accounts.forEachIndexed { i, a ->
            val d = drafts[a.accountId] ?: ShareDraft()
            val own = g.places.find { it.accountId == a.accountId }?.covered ?: 0
            fun change(to: ShareDraft) {
                drafts = drafts + (a.accountId to to)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val help = "Puedes asignar hasta ${said(a.free + own, a.currency)}."
                if (d.byPart) TextEntry(
                    a.name, d.text, { change(d.copy(text = it)) }, "share-$i", Modifier.weight(1.6f), help, "Escribe un porcentaje hasta 100.".takeIf { saving.submitted && !readShare(d).isReadable },
                    placeholder = "0", limit = 8, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                ) else AmountEntry(a.name, d.text, { change(d.copy(text = it)) }, "share-$i", Modifier.weight(1.6f), help = help, error = "Ese monto no se puede leer.".takeIf { saving.submitted && !readShare(d).isReadable })
                Labelled("Cómo", Modifier.weight(1f)) { Segment(listOf(false to "$", true to "%"), d.byPart, { if (it != d.byPart) change(ShareDraft(byPart = it)) }) }
            }
        }
    }
}
