package io.creies.keel.core.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.theme.palette

@Composable
fun Part(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(10.dp)) {
        Title(title)
        content()
    }
}

@Composable
fun Way(name: String, text: String, icon: ImageVector, tag: String, onClick: () -> Unit) = LineRow(
    Modifier.testTag(tag), onClick = onClick, icon = { Badge(icon, palette.accent) }, end = { Icon(Pictures.Next, null, Modifier.size(20.dp), palette.muted) },
) {
    Text(name)
    Muted(text)
}
