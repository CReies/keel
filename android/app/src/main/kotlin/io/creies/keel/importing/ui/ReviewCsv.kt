package io.creies.keel.importing.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.importing.domain.AmountColumns
import io.creies.keel.importing.domain.CsvOptions
import io.creies.keel.importing.domain.DateFormat
import io.creies.keel.importing.domain.DecimalMark
import io.creies.keel.importing.domain.ImportPart
import io.creies.keel.importing.domain.readingFor
import io.creies.keel.session.LocalSession

private enum class Layout(val label: String) {
    Single(tr("Con signo: menos es gasto")), Inverted(tr("Con signo: más es gasto")), Split(tr("En dos columnas"))
}

private fun layoutOf(a: AmountColumns) = when (a) {
    is AmountColumns.Split -> Layout.Split
    is AmountColumns.Single -> if (a.invert) Layout.Inverted else Layout.Single
}

/** The columns stay when the way of reading them changes. */
private fun AmountColumns.with(l: Layout): AmountColumns {
    val (first, second) = if (this is AmountColumns.Split) outflow to inflow else (this as AmountColumns.Single).column.let { it to it }
    return if (l == Layout.Split) AmountColumns.Split(first, second) else AmountColumns.Single(first, l == Layout.Inverted)
}

/** What the rows of a CSV mean for an account. */
@Composable
fun ReviewCsv(part: ImportPart.Csv, left: LazyListScope.() -> Unit, hasNext: Boolean, onDone: () -> Unit) {
    val model = importModel()
    val session = LocalSession.current
    val accounts by session.accounts.collectAsState(null)
    var options by remember { mutableStateOf<CsvOptions?>(null) }
    var account by remember { mutableStateOf<String?>(null) }
    var template by remember { mutableStateOf("") }
    val open = rememberOpen()
    val preview = rememberPreview(options) { model.preview(part, options) }
    val d = preview.value
    if (d == null) return preview.error?.let { Empty(it.message.orEmpty(), action = tr("Reintentar"), onClick = preview.retry) } ?: Loading()
    val own = accounts.orEmpty().filter { !it.archived && it.kind != AccountKind.Loan }
    val readings = remember(account, d) { account?.takeIf { d.rows.isNotEmpty() }?.let { listOf(readingFor(d, it)) }.orEmpty() }
    val o = d.options
    val headers = d.headers.mapIndexed { i, t -> t.ifEmpty { tr("Columna {value}", "value" to i + 1) } }
    val columns = headers.mapIndexed { i, t -> Option<Int?>(i, t) }
    ReviewReadings(
        part.name, readings, hasNext, onDone,
        blockedBy = when {
            d.rows.isEmpty() -> tr("Ninguna fila se puede leer con estas columnas.")
            account == null -> tr("{count} por importar. Elige la cuenta para seguir.", "count" to pluralize(d.rows.size, "movimiento"))
            preview.isStale || preview.error != null -> preview.error?.message ?: tr("Leyendo…")
            else -> null
        },
        onImport = { model.saveTemplate(template, d.headers, o) },
    ) {
        left()
        item("columns") {
            Column(Modifier.padding(start = Edge, end = Edge), Arrangement.spacedBy(16.dp)) {
                Title(part.name)
                Pick(tr("Cuenta"), listOf(Option<String?>(null, tr("Elige la cuenta"))) + own.map { Option<String?>(it.id, it.name) }, account, { account = it }, "csv-account")
                Sample(headers, d.sample)
                Muted(if (d.template != null) tr("Columnas de la plantilla {template}.", "template" to d.template) else tr("Keel dedujo las columnas. Revísalas."))
            }
        }
        group("options", tr("Columnas y formatos"), listOf(Unit), open) {
            Column(Modifier.padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp)) {
                val optional = listOf(Option<Int?>(null, tr("Ninguna"))) + columns
                fun send(next: CsvOptions) {
                    options = next
                }
                Pick(tr("Fecha"), columns, o.date, { it?.let { n -> send(o.copy(date = n)) } }, "csv-date")
                Pick(tr("Orden de la fecha"), DateFormat.entries.map { Option(it, it.label) }, o.dateFormat, { send(o.copy(dateFormat = it)) }, "csv-date-format")
                Pick(tr("Descripción"), optional, o.description, { send(o.copy(description = it)) }, "csv-description")
                Pick(tr("Los montos vienen"), Layout.entries.map { Option(it, it.label) }, layoutOf(o.amount), { send(o.copy(amount = o.amount.with(it))) }, "csv-layout")
                when (val a = o.amount) {
                    is AmountColumns.Split -> {
                        Pick(tr("Sale"), columns, a.outflow, { it?.let { n -> send(o.copy(amount = a.copy(outflow = n))) } }, "csv-outflow")
                        Pick(tr("Entra"), columns, a.inflow, { it?.let { n -> send(o.copy(amount = a.copy(inflow = n))) } }, "csv-inflow")
                    }
                    is AmountColumns.Single -> Pick(tr("Monto"), columns, a.column, { it?.let { n -> send(o.copy(amount = a.copy(column = n))) } }, "csv-amount")
                }
                Pick(tr("Saldo"), optional, o.balance, { send(o.copy(balance = it)) }, "csv-balance")
                Pick(tr("Los números se escriben"), DecimalMark.entries.map { Option(it, it.label) }, o.decimal, { send(o.copy(decimal = it)) }, "csv-decimal")
                TextEntry(
                    tr("Guardar estas columnas como"), template, { template = it }, "csv-template", help = tr("La próxima vez, un archivo con los mismos títulos se lee solo."),
                    placeholder = d.template ?: tr("Nombre del banco"), limit = 60,
                )
            }
        }
        group("ignored", if (d.ignored.size == 1) tr("Una fila que no se puede leer") else tr("Filas que no se pueden leer"), d.ignored, open) { Muted(tr("Fila {line}: {value}", "line" to it.line, "value" to it.reason.label), Modifier.padding(horizontal = Edge, vertical = 4.dp)) }
    }
}

/** The first rows as they come in the file. It moves sideways on its own. */
@Composable
private fun Sample(headers: List<String>, rows: List<List<String>>) {
    Row(Modifier.fillMaxWidth().card().horizontalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(16.dp)) {
        headers.forEachIndexed { i, h ->
            Column(Modifier.widthIn(max = 180.dp), Arrangement.spacedBy(4.dp)) {
                Text(h, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = Strong, style = MaterialTheme.typography.bodyMedium)
                rows.take(5).forEach { r -> Text(r.getOrNull(i).orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
