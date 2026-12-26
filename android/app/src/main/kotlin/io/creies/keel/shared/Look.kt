package io.creies.keel.shared

import androidx.compose.runtime.Immutable
import io.creies.keel.api.LookPiece
import io.creies.keel.api.LookPieceChange
import io.creies.keel.core.design.theme.Colors
import io.creies.keel.core.design.theme.THEMES
import io.creies.keel.core.design.theme.Theme
import io.creies.keel.core.design.theme.on
import java.text.Collator
import java.util.Locale
import kotlinx.serialization.Serializable

/**
 * How a person wants Keel to look, in pieces: the theme in use, the colors chosen for each theme of Keel and
 * the themes they made, and whether there are adornments over any of them. Each piece is changed, sent and received on its own. The web does the same in `look.ts`.
 */
@Serializable
data class LookState(/** Whether this phone follows the other devices. */ val sync: Boolean = true, val pieces: Map<String, LookEntry> = emptyMap())

@Serializable
data class LookEntry(val value: LookPiece?, val at: Long = 0, val pending: Boolean = false)

const val ACTIVE = "active"
/** Its `theme` only says `on`: a version that does not know it leaves it alone. */
const val ADORNMENTS = "adornments"
val WITH_ADORNMENTS = LookPiece("on")
const val MAX_MINE = 30

/** A theme as it is worn: one of Keel with its colors, or one the person made. */
@Immutable
data class Outfit(val id: String, val name: String, val theme: Theme, val colors: Colors, val mine: Boolean)

private val LookPiece?.colors get() = Colors(this?.accent, this?.paper, this?.chart)

val LookState.isAdorned get() = pieces[ADORNMENTS]?.value?.theme == WITH_ADORNMENTS.theme

val LookState.outfits: List<Outfit> get() = outfitsOn(null)

/** Without a date, today. */
fun LookState.outfitsOn(date: String?): List<Outfit> {
    val made = pieces.mapNotNull { (id, e) ->
        val name = e.value?.name ?: return@mapNotNull null
        // One made on a newer version, from a theme that is not here yet, waits without being lost.
        val theme = THEMES.find { it.id == e.value.theme } ?: return@mapNotNull null
        Outfit(id, name, theme.on(date), e.value.colors, mine = true)
    }
    return THEMES.map { Outfit(it.id, it.name, it.on(date), pieces[it.id]?.value.colors, mine = false) } + made
}

/** To choose among them. The order of the language takes long to load, and the first screen does not need it. */
val LookState.gallery: List<Outfit> get() {
    val (made, own) = outfits.partition { it.mine }
    if (made.size < 2) return own + made
    val order = Collator.getInstance(Locale.forLanguageTag("es"))
    return own + made.sortedWith { a, b -> order.compare(a.name, b.name).takeIf { it != 0 } ?: a.id.compareTo(b.id) }
}

val LookState.worn: Outfit get() = wornOn(null)

fun LookState.wornOn(date: String?): Outfit {
    // Most have not chosen anything, and this is on the way to the first screen.
    if (pieces.isEmpty()) return THEMES.first().let { Outfit(it.id, it.name, it, Colors(), mine = false) }
    val all = outfitsOn(date)
    return all.find { it.id == pieces[ACTIVE]?.value?.theme } ?: all.first()
}

fun LookState.change(changes: Map<String, LookPiece?>, now: Long) = copy(pieces = pieces + changes.mapValues { LookEntry(it.value, now, pending = true) })

val LookState.pending get() = if (sync) pieces.filterValues { it.pending } else emptyMap()

fun LookState.toSend(now: Long) = pending.map { (key, e) -> LookPieceChange(key, e.value, (now - e.at).coerceAtLeast(0)) }

/** What Keel has now wins, except over what changed here while it was answering. */
fun LookState.receive(sent: LookState, theirs: Map<String, LookPiece>): LookState {
    if (!sync) return this
    val meanwhile = pieces.filter { (key, e) -> e.pending && e !== sent.pieces[key] }
    return copy(pieces = theirs.mapValues { LookEntry(it.value) } + meanwhile)
}

/** For the first screen: how it was seen last, without saying whose it is. */
fun LookState.anonymous(): LookState {
    val o = worn
    val adorned = if (isAdorned) mapOf(ADORNMENTS to LookEntry(WITH_ADORNMENTS)) else emptyMap()
    if (o.theme === THEMES.first() && o.colors == Colors()) return LookState(pieces = adorned)
    return LookState(pieces = mapOf(ACTIVE to LookEntry(LookPiece(o.theme.id)), o.theme.id to LookEntry(o.colors.piece(o.theme.id))) + adorned)
}

fun Colors.piece(theme: String, name: String? = null) = LookPiece(theme, name, accent, paper, chart)
