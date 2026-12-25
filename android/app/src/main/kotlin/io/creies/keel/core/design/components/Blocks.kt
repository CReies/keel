package io.creies.keel.core.design.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.effects.gleam
import io.creies.keel.core.design.effects.turningOn
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.OnCard
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.design.theme.cardColor
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.design.theme.turnOf

/** Something on the left and an amount on the right. */
@Composable
fun LineRow(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, icon: @Composable (() -> Unit)? = null, end: @Composable () -> Unit, start: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = Edge, vertical = 9.dp),
        Arrangement.spacedBy(if (icon == null) 16.dp else 12.dp),
        Alignment.CenterVertically,
    ) {
        icon?.invoke()
        Column(Modifier.weight(1f), content = start)
        end()
    }
}

@Composable
fun Sheet(modifier: Modifier = Modifier, soft: Int = 0, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.padding(horizontal = Edge).fillMaxWidth().turningOn().card(soft).gleam()
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(16.dp),
    Arrangement.spacedBy(10.dp),
) { OnCard(soft) { content() } }

/** What goes together on the page: in the themes with cards, it has its own. Its content keeps the margin of the screen. */
@Composable
fun Block(soft: Int, modifier: Modifier = Modifier, gap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    if (finish.cards == Cards.Plain) return Column(modifier, Arrangement.spacedBy(gap), content = content)
    Column(modifier.padding(horizontal = Edge).fillMaxWidth().turningOn().card(soft).gleam().padding(vertical = 16.dp), Arrangement.spacedBy(gap)) { OnCard(soft) { content() } }
}

/** What is behind the content of a block. */
@Composable
fun blockColor(soft: Int) = if (finish.cards == Cards.Plain) palette.paper else cardColor(soft)

/** One of a list, with a line above or, in the themes with cards, in its own. */
@Composable
fun Entry(index: Int, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (finish.cards != Cards.Plain) return Column(modifier.padding(start = Edge, end = Edge, bottom = 10.dp).fillMaxWidth().card(turnOf(index))) { OnCard(turnOf(index)) { content() } }
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        content()
    }
}
