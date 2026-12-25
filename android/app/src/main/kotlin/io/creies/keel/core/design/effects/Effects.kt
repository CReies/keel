package io.creies.keel.core.design.effects

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import io.creies.keel.shared.Device
import kotlinx.coroutines.delay

/** Whether what only decorates may move. */
val LocalEffects = staticCompositionLocalOf { true }

/** Whether the phone was told to remove the animations. */
@Composable
fun rememberStill(): Boolean {
    var still by remember { mutableStateOf(!ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(Unit) {
        // Android does not keep it: this does, until it is removed.
        val listener = ValueAnimator.DurationScaleChangeListener { still = it == 0f }
        ValueAnimator.registerDurationScaleChangeListener(listener)
        onDispose { ValueAnimator.unregisterDurationScaleChangeListener(listener) }
    }
    return still
}

/** What the person chose, the battery saver and what the phone was told. Only asked for when something could move. */
@Composable
fun rememberEffects(device: Device, needed: Boolean): Boolean {
    val on by device.effects.collectAsState()
    val spares by device.effectsSpare.collectAsState()
    if (!needed || !on || rememberStill()) return false
    return !spares || !rememberSaver()
}

/** Whether the battery saver is on. */
@Composable
private fun rememberSaver(): Boolean {
    val context = LocalContext.current.applicationContext
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(power.isPowerSaveMode) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saving = power.isPowerSaveMode
            }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        saving = power.isPowerSaveMode
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saving
}

/** The time of what moves in the background. It is only read while drawing: nothing is composed again because of it. */
@Stable
class Clock {
    var seconds by mutableFloatStateOf(0f)
        private set

    /** Something is drawn once the first screen is there: it never waits for the adornments. */
    var started by mutableStateOf(false)
        private set

    /** When whoever opened Keel got in. */
    var greetedAt by mutableFloatStateOf(Float.NaN)
        private set

    fun greet() {
        if (greetedAt.isNaN()) greetedAt = seconds
    }

    suspend fun start() {
        repeat(2) { withFrameNanos {} }
        started = true
    }

    /** About thirty pictures per second are enough. Out of sight there are no frames, and it goes on from where it was. */
    suspend fun run() {
        var last = withFrameNanos { it }
        while (true) {
            delay(REST)
            withFrameNanos {
                seconds += (it - last).coerceAtMost(LONGEST) / 1e9f
                last = it
            }
        }
    }

    private companion object {
        const val REST = 26L
        const val LONGEST = 100_000_000L
    }
}

/** Goes on from one screen to the next, and from a session to another. */
private val clock = Clock()

@Composable
fun rememberClock(runs: Boolean): Clock {
    LaunchedEffect(Unit) { clock.start() }
    LaunchedEffect(runs) { if (runs) clock.run() }
    return clock
}
