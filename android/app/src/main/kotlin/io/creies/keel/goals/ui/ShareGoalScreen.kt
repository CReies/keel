package io.creies.keel.goals.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import io.creies.keel.core.language.tr
import io.creies.keel.goals.domain.ShareDraft
import io.creies.keel.goals.domain.readShare
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

@Composable
fun ShareGoalScreen(place: Place.ShareGoal) {
    val navigator = LocalNavigator.current
    val g = goalOf(place.id, tr("Dinero del objetivo")) ?: return
    val model = screenModel { draft -> ShareGoalViewModel(g, goals.all, tools, draft, goals::share) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    FormPage(
        tr("Dinero del objetivo"), tr("Guardar reparto"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && state.read.shares == null, isOffline = !state.isOnline,
    ) {
        Muted(tr("El dinero se queda en su cuenta. Con un porcentaje, el objetivo crece con ella."))
        state.read.accounts.forEachIndexed { i, a ->
            val d = state.form[a.accountId] ?: ShareDraft()
            val own = g.places.find { it.accountId == a.accountId }?.covered ?: 0
            val isUnreadable = state.attempt.submitted && !readShare(d).isReadable
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val help = tr("Puedes asignar hasta {amount}.", "amount" to said(a.free + own, a.currency))
                if (d.byPart) TextEntry(
                    a.name, d.text, { model.change(a.accountId, d.copy(text = it)) }, "share-$i", Modifier.weight(1.6f), help, tr("Escribe un porcentaje hasta 100.").takeIf { isUnreadable },
                    placeholder = "0", limit = 8, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                ) else AmountEntry(a.name, d.text, { model.change(a.accountId, d.copy(text = it)) }, "share-$i", Modifier.weight(1.6f), help = help, error = tr("Ese monto no se puede leer.").takeIf { isUnreadable }, currency = a.currency)
                Labelled(tr("Cómo"), Modifier.weight(1f)) { Segment(listOf(false to "$", true to "%"), d.byPart, { if (it != d.byPart) model.change(a.accountId, ShareDraft(byPart = it)) }) }
            }
        }
    }
}
