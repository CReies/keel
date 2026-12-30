package io.creies.keel

import android.app.Application
import androidx.work.Configuration
import io.creies.keel.core.database.Database
import io.creies.keel.core.language.choose
import io.creies.keel.core.language.isLanguageChosen
import io.creies.keel.core.language.language
import io.creies.keel.core.language.loadLanguage
import io.creies.keel.core.language.tr
import io.creies.keel.people.data.Access
import io.creies.keel.session.Device
import io.creies.keel.session.Session
import io.creies.keel.session.server.Pass
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class KeelApp : Application(), Configuration.Provider {
    val device by lazy { Device(this) }
    internal val file by lazy { Database(this) }
    private val current by lazy { MutableStateFlow(Session(this, device.pass())) }

    /** The one of who is in. Each session has its own, and nothing goes from one to another. */
    val sessions: StateFlow<Session> get() = current
    val session get() = current.value
    private var isOnScreen = false
    private var areWidgetsWritten = false

    /** Started only when something has to wait or, for the reminders, once the first screen is there. */
    override val workManagerConfiguration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        // Before anything is written, also the names that `Device` keeps: this is asked without it.
        loadLanguage(this, wasHere = getSharedPreferences("device", MODE_PRIVATE).contains("address"))
        // Read ahead: when the first screen asks for them they are already there.
        session.restore()
    }

    @Synchronized
    fun show() {
        isOnScreen = true
        session.start()
        // The language may have changed since they were drawn.
        if (!areWidgetsWritten) thread { restyleWidgets(this, device.widgetStyle.value) }
        areWidgetsWritten = true
    }

    @Synchronized
    fun hide() {
        isOnScreen = false
        session.stop()
    }

    /** `greeting` is told on the first screen. */
    @Synchronized
    fun enter(e: Access, greeting: String? = null) {
        if (!isLanguageChosen(this)) choose(this, language)
        replace(Session(this, device.logIn(e), greeting))
    }

    /** What was left running from a session that already ended does not close the next one. */
    @Synchronized
    fun leave(s: Session) {
        if (s !== session) return
        device.logOut(s.wardrobe.look.value)
        replace(Session(this, null))
    }

    /** Discard the old screens, local data and background work, keeping the same credentials and preferences. */
    @Synchronized
    fun startedOver(k: Session, pass: Pass) {
        if (k !== session) return
        device.forgetEarlierNotices()
        val next = Session(this, pass, tr("Todo eliminado"))
        replace(next)
        if (!isOnScreen) {
            next.sync.start()
            next.reminders.later()
        }
        restyleWidgets(this, device.widgetStyle.value)
    }

    private fun replace(next: Session) {
        session.close()
        current.value = next
        next.restore()
        if (isOnScreen) next.start()
    }
}
