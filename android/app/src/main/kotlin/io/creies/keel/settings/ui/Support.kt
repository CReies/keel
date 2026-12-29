package io.creies.keel.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr

/** In the red of each theme, which already reads well on the paper and under it. */
@Composable
internal fun SupportButton(onClick: () -> Unit) {
    val p = palette
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 16.dp).defaultMinSize(minHeight = 48.dp).testTag("support").semantics { role = Role.Button },
        shape = finish.button,
        color = p.alert,
        contentColor = p.paper,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(Pictures.Heart, null, Modifier.size(20.dp))
            Text(tr("Apoyar Keel"), style = MaterialTheme.typography.labelLarge)
        }
    }
}
