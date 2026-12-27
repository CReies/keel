package io.creies.keel.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.solid
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette

/** A drawing in a circle. It only accompanies a name: whoever does not see it misses nothing. */
@Composable
fun Badge(icon: ImageVector, color: Color, modifier: Modifier = Modifier, solid: Boolean = false, size: Dp = 38.dp) {
    val p = palette
    val f = finish
    val shape = if (f.cards == Cards.Plain || f.cards == Cards.Line) CircleShape else RoundedCornerShape(minOf(f.corners.badge, size * 0.36f))
    val lit = f.cards == Cards.Lit && !solid
    // With a single accent, a list is not full of it.
    val outlined = f.cards == Cards.Line && !solid
    Box(modifier.solid(Solid.Drawing).size(size).then(if (lit) Modifier.border(f.border, color, shape) else if (outlined) Modifier.border(f.border, p.border, shape) else Modifier.background(if (solid) color else color.copy(alpha = 0.15f), shape)), Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.54f), if (solid) p.onHue else if (outlined && color != p.muted) p.ink else color)
    }
}
