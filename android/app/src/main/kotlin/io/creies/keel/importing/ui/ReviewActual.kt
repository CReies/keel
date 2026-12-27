package io.creies.keel.importing.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.importing.domain.AccountTarget
import io.creies.keel.importing.domain.ActualAccount
import io.creies.keel.importing.domain.ActualImport
import io.creies.keel.importing.domain.ActualOptions
import io.creies.keel.importing.domain.ImportPart
import io.creies.keel.importing.domain.Target
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

@Composable
fun ReviewActual(part: ImportPart.Actual, left: LazyListScope.() -> Unit, hasNext: Boolean, onDone: () -> Unit) {
    val session = LocalSession.current
    val all by session.accounts.collectAsState(null)
    val saving = rememberSaving()
    val open = rememberOpen()
    var targets by remember { mutableStateOf<List<AccountTarget>>(emptyList()) }
    val statements = remember { part.statements.flatMap { it.statements } }
    val preview = rememberPreview(targets) { session.client.imports.actual(part.file.data, ActualOptions(statements, targets), confirm = false) }
    var done by remember { mutableStateOf<ActualImport?>(null) }
    done?.let { d ->
        return ImportResult(d.created, d.accounts.mapNotNull { x -> (x.target.target as? Target.Use)?.let { ImportedAccount(x.name, Place.AccountPage(it.accountId), Currency.COP, x.comparisons) } }, hasNext, onDone)
    }
    val d = preview.value
    if (d == null) return preview.error?.let { Empty(it.message.orEmpty(), action = "Reintentar", onClick = preview.retry) } ?: Loading()
    fun change(t: AccountTarget) {
        targets = d.accounts.map { if (it.target.key == t.key) t else it.target }
    }
    ReviewPage({
        ImportFooter(
            d.created, saving.busy || preview.isStale && preview.error == null, "Elige al menos una cuenta.".takeIf { d.accounts.all { it.target.target == Target.Skip } },
            saving.error ?: preview.error?.message,
        ) {
            var answer: ActualImport? = null
            saving.save(preview.error == null, { done = answer }) { answer = session.client.imports.actual(part.file.data, ActualOptions(statements, targets), confirm = true) }
        }
    }) {
        left()
        item("title") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(6.dp)) {
                Title("Historial de Actual")
                Muted(if (statements.isEmpty()) "Si agregas también los extractos, cada cuenta se compara con ellos y entra hasta la fecha del último." else "Los extractos mandan: cada cuenta entra hasta la fecha del último.")
                if (d.alreadyImported > 0) Muted("${pluralize(d.alreadyImported, "movimiento")} ya ${if (d.alreadyImported == 1) "estaba y no se repite" else "estaban y no se repiten"}.")
                if (d.newCategories.isNotEmpty()) Muted("${if (d.newCategories.size == 1) "Se crea la categoría" else "Se crean las categorías"} ${d.newCategories.joinToString(", ")}.")
                if (d.zeroAmounts > 0) Muted(if (d.zeroAmounts == 1) "Un movimiento en cero no se importa." else "${d.zeroAmounts} movimientos en cero no se importan.")
            }
        }
        d.accounts.forEach { x ->
            val key = x.target.key
            val skipped = x.target.target == Target.Skip
            item(key) { AccountReview(x, all.orEmpty(), ::change) }
            if (!skipped) {
                group("$key only", "Solo en el extracto, entran", x.statementOnly, open) { RowLine(it, Currency.COP) }
                group("$key left", "Solo en Actual, quedan por fuera", x.actualOnly, open) { RowLine(it, Currency.COP) }
                group("$key balance", "El extracto no los detalla, pero su saldo los confirma", x.confirmedByBalance, open) { RowLine(it, Currency.COP) }
            }
        }
    }
}

@Composable
private fun AccountReview(x: ActualAccount, accounts: List<Account>, onChange: (AccountTarget) -> Unit) {
    val t = x.target
    val target = t.target
    val skipped = target == Target.Skip
    Column(Modifier.padding(top = 24.dp, bottom = 6.dp)) {
        Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title(x.name, Modifier.weight(1f))
                if (!skipped) Amount(x.keelBalance, Currency.COP)
            }
            // An account of its own keeps the kind that was chosen.
            val create = target as? Target.Create ?: Target.Create(x.name, AccountKind.Bank)
            val options = listOf(Option<Target>(create, "Cuenta nueva")) + accounts.filter { it.kind != AccountKind.Loan }.map { Option<Target>(Target.Use(it.id), "Unir con ${it.name}") } + Option<Target>(Target.Skip, "No importar")
            Pick("Destino", options, target, { onChange(t.copy(target = it)) }, "actual-target")
            if (target is Target.Create) Pick("Tipo", AccountKind.entries.filter { it != AccountKind.Loan }.map { Option(it, it.label) }, target.kind, { onChange(t.copy(target = target.copy(kind = it))) }, "actual-kind")
            if (!skipped && !x.hasStatements) DateEntry("Hasta", t.to, { onChange(t.copy(to = it)) }, "actual-to")
            Muted(
                if (skipped) "No entra."
                else listOfNotNull(
                    "${if (x.included == 1) "Entra" else "Entran"} ${pluralize(x.included, "movimiento")}${t.to?.let { " hasta el ${shortDate(it)}" }.orEmpty()}.",
                    if (x.after == 0) null else if (x.after == 1) "Queda 1 posterior por fuera." else "Quedan ${x.after} posteriores por fuera.",
                    if (x.hasStatements) null else "Sin extracto para comparar.",
                ).joinToString(" "),
            )
        }
        if (!skipped) {
            Comparisons(x.comparisons, Currency.COP)
            x.gaps.forEach { (a, b) -> Muted("Falta un extracto entre el ${shortDate(a)} y el ${shortDate(b)}.", Modifier.padding(horizontal = Edge)) }
        }
    }
}
