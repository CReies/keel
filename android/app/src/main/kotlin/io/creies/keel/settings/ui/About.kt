package io.creies.keel.settings.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Part
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.settings.domain.SOURCE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun About(open: (String) -> Unit) {
    val navigator = LocalNavigator.current
    Part(tr("Acerca de Keel")) {
        Muted(tr("Es software libre, con licencia AGPL 3.0 o posterior."))
        Action(tr("Ver el código")) { open(SOURCE) }
        Action(tr("Licencias"), Modifier.testTag("licenses")) { navigator.open(Place.Licenses) }
    }
}

/** What others ask to keep. It is long: it is drawn by paragraphs. */
@Composable
fun LicensesScreen() {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val paragraphs by produceState(emptyList<String>()) { value = withContext(Dispatchers.IO) { notices(context) } }
    Column(Modifier.fillMaxSize()) {
        Header(tr("Licencias"), navigator::back)
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize().testTag("notices"), contentPadding = PaddingValues(Edge, 0.dp, Edge, 24.dp)) {
                items(paragraphs) { Text("$it\n", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** What separates the parts in a plain text. */
private val RULE = Regex("(?m)^[=-]{5,}\\s*$")

/** The same file as the web, which `pnpm build:phone` leaves next to the reader. */
private fun notices(context: Context): List<String> =
    context.assets.open("pdf/licencias.txt").bufferedReader().use { it.readText() }.removePrefix("\uFEFF").replace(RULE, "").split("\n\n").map(String::trim).filter(String::isNotEmpty)
