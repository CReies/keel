package io.creies.keel.session.server

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Whether Keel answers. The phone may have a network and still not reach it. */
data class Link(val online: Boolean = true, /** When what is seen was asked, in milliseconds. */ val seenAt: Long = 0)

private const val EVERY = 15_000L

/** Follows whether Keel answers. While the app is on screen, it also runs [check] every so often and as soon as there is a network. */
class Connection(private val app: Context, private val scope: CoroutineScope, private val onBack: () -> Unit, private val check: () -> Unit) {
    private val link = MutableStateFlow(Link())
    val state: StateFlow<Link> = link

    fun seen(at: Long) {
        while (true) {
            val before = link.value
            if (at <= before.seenAt || link.compareAndSet(before, before.copy(seenAt = at))) return
        }
    }

    fun answered(reached: Boolean) {
        while (true) {
            val before = link.value
            if (before.online == reached) return
            if (link.compareAndSet(before, before.copy(online = reached))) {
                if (reached) onBack()
                return
            }
        }
    }

    private var watch: Job? = null
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = check()
    }

    val isWatched get() = watch != null

    fun watch() {
        app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
        watch = scope.launch {
            while (true) {
                delay(EVERY)
                check()
            }
        }
    }

    fun stop() {
        watch?.cancel() ?: return
        watch = null
        app.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
    }
}
