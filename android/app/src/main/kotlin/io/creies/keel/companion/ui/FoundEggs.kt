package io.creies.keel.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.creies.keel.companion.domain.ENOUGH
import io.creies.keel.core.language.tr

/** Only the dots, that fill up. Whoever does not see them hears how many there are. */
class FoundEggs(val eggs: Int) : SnackbarVisuals {
    override val message = tr("{value} de {name}", "value" to eggs, "name" to ENOUGH)
    override val actionLabel: String? = null
    override val withDismissAction = false
    override val duration = SnackbarDuration.Short
}

/** What is told at the bottom of the screen. */
@Composable
fun Notice(data: SnackbarData) {
    val found = data.visuals as? FoundEggs ?: return Snackbar(data)
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
        Row(
            Modifier.testTag("dots").semantics { contentDescription = found.message }
                .background(colors.inverseSurface, CircleShape).padding(horizontal = 20.dp, vertical = 16.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            repeat(ENOUGH) { i ->
                val dot = Modifier.size(14.dp).border(2.dp, colors.inverseOnSurface, CircleShape)
                Box(if (i < found.eggs) dot.background(colors.inverseOnSurface, CircleShape) else dot)
            }
        }
    }
}
