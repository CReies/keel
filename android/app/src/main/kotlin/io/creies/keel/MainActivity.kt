package io.creies.keel

import android.app.ActivityManager
import android.app.ApplicationStartInfo
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.lifecycleScope
import io.creies.keel.api.TransactionKind
import io.creies.keel.bank.NOTICE
import io.creies.keel.bank.OWNER
import io.creies.keel.bank.REVIEW
import io.creies.keel.core.format.today
import io.creies.keel.schedules.DUE
import io.creies.keel.schedules.placeOf
import io.creies.keel.shared.ThemeChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RECORD = "io.creies.keel.RECORD"
private const val KIND = "kind"
/** To the Banker. */
const val TALK = "io.creies.keel.TALK"

fun recordIntent(context: Context, kind: TransactionKind): Intent = Intent(RECORD, null, context, MainActivity::class.java).putExtra(KIND, kind.code)

/** When the form was asked for, on the clock that starts with the phone, and for what. */
class ToRecord(val since: Long, val kind: TransactionKind)

/** Out for longer than this, it asks for the fingerprint again. */
private const val AWAY = 60_000L

/** What the screens need to know of the activity. */
class Gate {
    var isOpen by mutableStateOf(false)

    /** The form was asked for from the icon or the widget. */
    var wantsToRecord by mutableStateOf<ToRecord?>(null)

    var wantsToTalk by mutableStateOf(false)

    /** The notification of the bank that was tapped. */
    var wantsToReview by mutableStateOf<String?>(null)

    /** The reminder of a payment that was tapped. */
    var wantsToPay by mutableStateOf<Place?>(null)

    /** To dress it with the season. Not known until it changes: the first screen does not need it. */
    var day by mutableStateOf<String?>(null)

    /** The camera or the gallery were opened from here: coming back is not coming from outside. */
    var isOutOnPurpose = false

    /** What was tapped is of who was in. Recording and talking are for anyone. */
    fun forget() {
        wantsToReview = null
        wantsToPay = null
    }
}

class MainActivity : ComponentActivity() {
    private val app get() = application as KeelApp
    private val gate = Gate()
    private var leftAt: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before there is a window: later, the first screen keeps the icons of the splash screen.
        val theme = app.device.theme.value
        useBars(if (theme == ThemeChoice.System) resources.configuration.isNightModeActive else theme == ThemeChoice.Dark)
        // The list of recent apps does not show the amounts.
        setRecentsScreenshotEnabled(false)
        if (savedInstanceState == null) read(intent, Process.getStartElapsedRealtime())
        setContent {
            val keel by app.keels.collectAsState()
            App(keel, gate) { dark, paper -> useBars(dark, paper) }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            // After the first screen, so as not to delay it.
            delay(2_000)
            offerShortcut()
        }
    }

    private fun useBars(dark: Boolean, paper: Color? = null) {
        // It shows behind the keyboard while it comes and goes.
        if (paper != null) window.setBackgroundDrawable(paper.toArgb().toDrawable())
        val clear = android.graphics.Color.TRANSPARENT
        val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
        enableEdgeToEdge(style, style)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent, SystemClock.elapsedRealtime())
    }

    private fun read(intent: Intent, since: Long) {
        when (intent.action) {
            RECORD -> {
                val kind = intent.getStringExtra(KIND)
                gate.wantsToRecord = ToRecord(since, TransactionKind.entries.find { it.code == kind } ?: TransactionKind.Expense)
            }
            TALK -> gate.wantsToTalk = true
            REVIEW -> if (isOwn(intent)) gate.wantsToReview = intent.getStringExtra(NOTICE)
            DUE -> if (isOwn(intent)) gate.wantsToPay = placeOf(intent)
        }
    }

    private fun isOwn(intent: Intent) = app.keel.isOwn(intent.getStringExtra(OWNER))

    override fun onStart() {
        super.onStart()
        val left = leftAt
        if (left != null && !gate.isOutOnPurpose && SystemClock.elapsedRealtime() - left > AWAY) gate.isOpen = false
        gate.isOutOnPurpose = false
        if (left != null) gate.day = today()
        app.show()
    }

    override fun onStop() {
        super.onStop()
        leftAt = SystemClock.elapsedRealtime()
        app.hide()
    }

    /** Holding the icon offers «Registrar», which can also be dragged to the home screen. */
    private fun offerShortcut() {
        val shortcut = ShortcutInfo.Builder(this, "record")
            .setShortLabel("Registrar")
            .setLongLabel("Registrar un movimiento")
            .setIcon(Icon.createWithResource(this, R.drawable.shortcut_record))
            .setIntent(recordIntent(this, TransactionKind.Expense))
            .build()
        getSystemService(ShortcutManager::class.java).dynamicShortcuts = listOf(shortcut)
    }
}

/** How long the last cold start took, from the tap on the icon to the first screen, as the phone measured it. */
fun lastColdStart(context: Context): Long? {
    val starts = context.getSystemService(ActivityManager::class.java).getHistoricalProcessStartReasons(10)
    return starts.filter { it.startType == ApplicationStartInfo.START_TYPE_COLD }.firstNotNullOfOrNull {
        val at = it.startupTimestamps
        val from = at[ApplicationStartInfo.START_TIMESTAMP_LAUNCH]
        val to = at[ApplicationStartInfo.START_TIMESTAMP_FIRST_FRAME]
        if (from != null && to != null && to > from) (to - from) / 1_000_000 else null
    }
}
