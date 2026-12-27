package io.creies.keel.look.domain

import kotlinx.serialization.Serializable

/** The one in use, the colors chosen for a theme of Keel, or a theme the person made, with its name. As in `web/src/api/types`. */
@Serializable
data class LookPiece(val theme: String, val name: String? = null, val accent: String? = null, val paper: String? = null, val chart: String? = null)

@Serializable
data class LookPieceChange(
    val key: String,
    /** `null` removes it. */
    val value: LookPiece?,
    /** How long ago it was changed, in milliseconds: the clock of a phone may be wrong. */
    val ago: Long,
)

@Serializable
data class LookChange(val changes: List<LookPieceChange>)

@Serializable
data class LookPieces(val pieces: Map<String, LookPiece>)
