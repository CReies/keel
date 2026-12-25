package io.creies.keel.look.data

import io.creies.keel.api.LookChange
import io.creies.keel.api.LookPieceChange
import io.creies.keel.api.LookPieces
import io.creies.keel.core.network.Http

class LookApi(private val http: Http) {
    /** How the person wants Keel to look, with what changed on the phone. */
    suspend fun look(changes: List<LookPieceChange>) =
        (if (changes.isEmpty()) http.get(LookPieces.serializer(), "/look") else http.write(LookPieces.serializer(), "PUT", "/look", LookChange.serializer(), LookChange(changes))).pieces
}
