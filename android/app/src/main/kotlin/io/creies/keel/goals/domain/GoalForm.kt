package io.creies.keel.goals.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.format
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.toInput
import io.creies.keel.core.language.tr
import kotlinx.serialization.Serializable

/** The same rules as `web/src/goals/model.ts`. */

/** What is typed about an account. Empty: the goal takes nothing from it. */
@Serializable
data class ShareDraft(val byPart: Boolean = false, val text: String = "")

fun draftOf(s: Share?): ShareDraft = when (s) {
    null -> ShareDraft()
    is Share.Fixed -> ShareDraft(text = toInput(s.amount))
    is Share.Part -> ShareDraft(byPart = true, text = formatDecimal(s.percent))
}

private val NOTHING = Regex("""^0*(,0*)?$""")
private val PERCENT = Regex("""^(\d{1,3})(?:[.,](\d{1,4}))?$""")

/** What an account is asked for: something, nothing, or it cannot be read. */
class Typed(val share: Share?, val isReadable: Boolean = true)

fun readShare(d: ShareDraft): Typed {
    val t = d.text.trim()
    if (NOTHING.matches(t)) return Typed(null)
    if (!d.byPart) return parseAmount(t)?.takeIf { it > 0 }?.let { Typed(Share.Fixed(it)) } ?: Typed(null, isReadable = false)
    val (whole, rest) = PERCENT.matchEntire(t)?.destructured ?: return Typed(null, isReadable = false)
    if (whole.toInt() > 100 || (whole.toInt() == 100 && rest.any { it != '0' })) return Typed(null, isReadable = false)
    return Typed(Share.Part(if (rest.isEmpty()) whole else "$whole.$rest"))
}

/** What the accounts are asked for, or nothing if one cannot be read. */
fun readShares(drafts: Map<String, ShareDraft>): List<GoalShare>? {
    val all = drafts.mapValues { readShare(it.value) }
    if (all.values.any { !it.isReadable }) return null
    return all.mapNotNull { (account, t) -> t.share?.let { GoalShare(account, it) } }
}

/** `2,5 meses`, `1 mes`. */
fun monthsText(tenths: Long): String =
    if (tenths % 10 != 0L) tr("{value} meses", "value" to localDecimals("${tenths / 10}.${tenths % 10}")) else pluralize((tenths / 10).toInt(), "mes", "meses")

/** Open or already ended. */
fun GoalList.find(id: String): Goal? = (goals + closed).find { it.id == id }

fun lastsText(tenths: Long): String? = when {
    tenths <= 0 -> null
    tenths < 10 -> tr("unos {value} días", "value" to tenths * 3)
    else -> monthsText(tenths)
}

fun stageName(m: Milestone, currency: Currency, hidden: Boolean = false): String =
    m.months?.let { pluralize(it, "mes", "meses") } ?: if (hidden) tr("monto oculto") else format(m.amount, currency)

fun nextStage(g: Goal): Milestone? = g.milestones.firstOrNull { !it.reached }

/** Ignore empty rows. A stage must come before the target. */
fun readStages(texts: List<String>, target: Long?): List<Long>? = texts.filterNot { it.isBlank() }.map { text ->
    parseAmount(text)?.takeIf { it > 0 && (target == null || it < target) } ?: return null
}

/** How far along it is, from 0 to 1. */
fun Goal.progress(): Float = if (target > 0) (saved.toDouble() / target).toFloat().coerceIn(0f, 1f) else 0f

@Serializable
data class GoalForm(
    val kind: GoalKind = GoalKind.Saving,
    val name: String = "",
    val currency: Currency = mainCurrency(),
    val months: Int = 3,
    /** Until something is typed, what those months cost. */
    val target: String? = null,
    val deadline: String? = null,
    val stops: List<Int> = emptyList(),
    val amounts: List<String> = emptyList(),
    val stagesChanged: Boolean = false,
)

fun formOf(g: Goal?): GoalForm = if (g == null) GoalForm() else GoalForm(
    g.kind, g.name, g.currency, g.months ?: 3, toInput(g.target), g.deadline,
    stops = g.milestones.mapNotNull { it.months },
    amounts = g.milestones.filter { it.months == null }.map { toInput(it.amount) },
)

/** What the form means with what is spent in a month. */
class GoalReading(val form: GoalForm, private val expenses: Long?) {
    val isEmergency = form.kind == GoalKind.Emergency
    val name = form.name.ifEmpty { if (isEmergency) tr("Fondo de emergencia") else "" }
    val target: String = form.target ?: if (isEmergency && expenses != null && expenses > 0) toInput((expenses * form.months + 50) / 100 * 100) else ""
    private val value = parseAmount(target)?.takeIf { it > 0 }
    val nameError = tr("Escribe para qué ahorras.").takeIf { name.isBlank() }
    val targetError = tr("Escribe cuánto necesitas.").takeIf { value == null }
    private val milestones = if (isEmergency) form.stops.filter { it < form.months }.map { it.toLong() } else readStages(form.amounts, value)
    val stagesError = tr("Cada etapa es un monto menor que la meta.").takeIf { milestones == null }
    val isReady = nameError == null && targetError == null && stagesError == null

    /** An older cached goal may not know its stages. Keel still filters them when the target or kind changes. */
    fun data(editing: Boolean = false) = GoalData(
        name.trim(), form.kind, value!!, form.months.takeIf { isEmergency }, form.deadline,
        milestones = milestones.takeIf { !editing || form.stagesChanged },
    )
}
