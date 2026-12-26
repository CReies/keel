package io.creies.keel.schedules.data

import android.content.Context
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.closes
import io.creies.keel.schedules.canRemind
import io.creies.keel.schedules.remindLater
import io.creies.keel.schedules.stopReminding
import io.creies.keel.schedules.tellDues
import io.creies.keel.session.Session
import kotlinx.coroutines.withTimeoutOrNull

/** The reminders of what has to be paid. */
class DueReminders(private val app: Context, private val session: Session) {
    /** Each morning, also with the app closed. */
    fun later() {
        if (session.isIn && session.device.reminds.value && canRemind(app)) remindLater(app) else stopReminding(app)
    }

    /** Without a connection, with what was known the last time. */
    suspend fun remind() {
        session.outbox.load()
        session.agenda.restoreFirst()
        try {
            withTimeoutOrNull(30_000) { session.agenda.refreshFirst() }
        } catch (e: ApiError) {
            if (e.closes) return session.closeHere()
        }
        if (session.isIn) tellDues(app, session.agenda.reminders(), session.device.hidden.value, session.user)
    }
}
