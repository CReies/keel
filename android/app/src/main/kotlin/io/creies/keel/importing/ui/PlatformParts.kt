package io.creies.keel.importing.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.components.saidUnits
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.importing.domain.OperationStatus
import io.creies.keel.importing.domain.PlatformStatements
import io.creies.keel.importing.domain.ReadOperation
import io.creies.keel.importing.domain.StatementRow
import io.creies.keel.importing.domain.UnitsComparison
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.investments.domain.nameOf

/** What the platform says there is of each thing against what Keel gives. */
@Composable
internal fun UnitsCompared(list: List<UnitsComparison>) {
    if (list.isEmpty()) return
    val different = list.filter { it.platform != it.keel }
    Column(Modifier.padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(4.dp)) {
        if (different.isEmpty()) return@Column Text(tr("Las unidades coinciden con la plataforma."), color = palette.inflow, fontWeight = Strong)
        Problem(tr("Las unidades no coinciden con la plataforma."))
        different.forEach { Muted(tr("{name}, al {date}: la plataforma dice {units} y Keel, {units2}.", "name" to it.name, "date" to shortDate(it.to), "units" to saidUnits(it.platform), "units2" to saidUnits(it.keel))) }
    }
}

/** «Compra de Demo Corp», with its units and its commission. */
@Composable
internal fun OperationLine(p: PlatformStatements, x: ReadOperation, onToggle: () -> Unit) {
    val o = x.operation
    val asset = p.assets.find { it.code == o.asset }
    val note = listOfNotNull(if (o.kind == OperationKind.Dividend) null else saidUnits(o.units), if (o.fee > 0) tr("comisión {value}", "value" to said(o.fee, p.currency)) else null)
    RowLine(StatementRow(o.date, tr("{value} de {name}", "value" to nameOf(o.kind, asset?.kind ?: AssetKind.Stock), "name" to (asset?.name ?: o.asset)), o.cash), p.currency, note.joinToString("") { ", $it" }) {
        when (x.status) {
            OperationStatus.New -> Action(tr("Omitir"), look = Look.Quiet, onClick = onToggle)
            OperationStatus.Skipped -> Action(tr("Incluir"), look = Look.Quiet, onClick = onToggle)
            else -> Unit
        }
    }
}
