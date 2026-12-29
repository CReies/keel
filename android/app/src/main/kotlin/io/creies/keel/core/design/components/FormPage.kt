package io.creies.keel.core.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.language.tr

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
            else if (isIncomplete) Problem(tr("Falta algo por completar. Está en rojo, en su campo."), Modifier.testTag("incomplete"))
            if (isOffline) Muted(tr("Para guardar esto necesitas conexión con Keel."))
            Action(if (saving) tr("Guardando…") else save, Modifier.fillMaxWidth().testTag("save"), Look.Strong, !saving && !isOffline, onSave)
        }
    }
}
