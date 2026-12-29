package io.creies.keel.companion.domain

import io.creies.keel.look.domain.LookPiece
import io.creies.keel.look.domain.LookState

/**
 * The eggs somebody found and who keeps their Banker company. They travel with the pieces of the look, that are
 * already of each person and work without a connection. A version that does not know them leaves them alone.
 */
const val EGGS = "eggs"
const val BANKER = "banker"
const val ENOUGH = 5
const val NOBODY = "none"
const val LONGEST_NAME = 20

/** `asked` is whether they already chose, even if it was nothing. One of their own may not be there any more. */
data class Company(val asked: Boolean, val name: String? = null, val pet: String? = null)

val LookState.eggs: Int get() = pieces[EGGS]?.value?.theme?.toIntOrNull()?.coerceIn(0, ENOUGH) ?: 0
val LookState.isUnlocked get() = eggs >= ENOUGH

val LookState.company: Company get() {
    val piece = pieces[BANKER]?.value ?: return Company(asked = false)
    return Company(asked = true, piece.name?.ifEmpty { null }, piece.theme.takeIf { id -> isOwn(id) || Pet.entries.any { it.id == id } })
}

fun oneMore(s: LookState) = mapOf(EGGS to LookPiece("${(s.eggs + 1).coerceAtMost(ENOUGH)}"))

fun chosen(name: String, pet: String?) = mapOf(BANKER to LookPiece(pet ?: NOBODY, name.trim().ifEmpty { null }))
