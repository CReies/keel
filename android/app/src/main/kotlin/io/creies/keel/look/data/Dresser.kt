package io.creies.keel.look.data

import io.creies.keel.api.LookPiece
import io.creies.keel.core.network.ApiError
import io.creies.keel.offline.Wardrobe
import io.creies.keel.session.Session
import io.creies.keel.session.apart
import kotlinx.coroutines.launch

/** Sends how the person wants Keel to look, and takes what changed on another device. */
class Dresser(private val wardrobe: Wardrobe, private val session: Session) {
    suspend fun dress() = apart { wardrobe.sync() }

    fun dressSoon() {
        if (!session.isIn) return
        session.scope.launch {
            try {
                dress()
            } catch (_: ApiError) {
                session.closeHere()
            }
        }
    }

    fun change(pieces: Map<String, LookPiece?>) {
        wardrobe.change(pieces)
        dressSoon()
    }

    fun follow(sync: Boolean) {
        wardrobe.follow(sync)
        dressSoon()
    }
}
