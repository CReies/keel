package io.creies.keel

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.work.BackoffPolicy
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.creies.keel.api.Account
import io.creies.keel.api.ApiError
import io.creies.keel.api.Category
import io.creies.keel.api.Client
import io.creies.keel.api.Filter
import io.creies.keel.api.Proposal
import io.creies.keel.api.Suggestions
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.bank.BankApp
import io.creies.keel.bank.Desk
import io.creies.keel.bank.Inbox
import io.creies.keel.bank.Listener
import io.creies.keel.bank.Movement
import io.creies.keel.bank.Notice
import io.creies.keel.bank.Outcome
import io.creies.keel.bank.automaticOf
import io.creies.keel.bank.canTell
import io.creies.keel.bank.outcomeOf
import io.creies.keel.bank.tell
import io.creies.keel.bank.tellSaved
import io.creies.keel.bank.tidyPlace
import io.creies.keel.bank.untell
import io.creies.keel.bank.untellAll
import io.creies.keel.importing.Importing
import io.creies.keel.offline.Kept
import io.creies.keel.offline.Outbox
import io.creies.keel.offline.RECENT
import io.creies.keel.offline.Store
import io.creies.keel.offline.asTransaction
import io.creies.keel.offline.withQueued
import io.creies.keel.panel.Board
import io.creies.keel.panel.Period
import io.creies.keel.plans.Plans
import io.creies.keel.schedules.Agenda
import io.creies.keel.schedules.canRemind
import io.creies.keel.schedules.remindLater
import io.creies.keel.schedules.stopReminding
import io.creies.keel.schedules.tellDues
import io.creies.keel.schedules.untellPaid
import io.creies.keel.shared.Device
import io.creies.keel.shared.pluralize
import io.creies.keel.shared.today
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer

class KeelApp : Application(), Configuration.Provider {
    val keel by lazy { Keel(this) }

    /** Started only when something has to wait or, for the reminders, once the first screen is there. */
    override val workManagerConfiguration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        // Read ahead: when the first screen asks for them they are already there.
        keel.restore()
    }
}

/** A line at the bottom of the screen, with a way back if there is one. */
class Said(val text: String, val undo: (suspend () -> Unit)? = null)

/** Whether Keel answers. The phone may have a network and still not reach it. */
data class Connection(val online: Boolean = true, /** When what is seen was asked, in milliseconds. */ val seenAt: Long = 0)

private const val EVERY = 15_000L

/** The pieces of the app, and what keeps it up to date. */
class Keel(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val device = Device(app)

    private val link = MutableStateFlow(Connection())
    val connection: StateFlow<Connection> = link

    val client = Client(device, onAnswer = ::answered)
    private val store = Store(app)
    val outbox: Outbox = Outbox(client, client, store, isOnline = { link.value.online }, onQueued = ::sendLater, onSent = { agenda.arrived(it) })

    private val keptAccounts = Kept(store, "accounts", ListSerializer(Account.serializer())) { client.get(ListSerializer(Account.serializer()), "/accounts") }
    private val keptCategories = Kept(store, "categories", ListSerializer(Category.serializer())) { client.get(ListSerializer(Category.serializer()), "/categories") }
    private val keptSuggestions = Kept(store, "suggestions", Suggestions.serializer()) { client.get(Suggestions.serializer(), "/suggestions") }
    private val keptRecent = Kept(store, "recent", ListSerializer(Transaction.serializer()), ::askRecent)
    private val kept = listOf(keptAccounts, keptCategories, keptSuggestions, keptRecent)

    val board = Board(store, client)
    val agenda: Agenda = Agenda(store, client, outbox.list, scope)
    val plans = Plans(store, client)
    val importing = Importing(client, scope)
    val inbox = Inbox(read = { store.read("desk", Desk.serializer())?.first }, write = { store.write("desk", Desk.serializer(), it, System.currentTimeMillis()) })

    /** With what is still to be sent already in their balances. `null` while there is nothing to show. */
    val accounts: Flow<List<Account>?> = combine(keptAccounts.value, outbox.list) { list, queued -> list?.let { withQueued(it, queued, today()) } }
    val categories: StateFlow<List<Category>?> = keptCategories.value
    val suggestions: StateFlow<Suggestions?> = keptSuggestions.value
    val recent: StateFlow<List<Transaction>?> = keptRecent.value

    /** Goes up when something may have changed: the screens that ask on their own ask again. */
    private val round = MutableStateFlow(0)
    val changes: StateFlow<Int> = round

    /** Why the accounts could not be read, if they never could. */
    private val trouble = MutableStateFlow<ApiError?>(null)
    val failure: StateFlow<ApiError?> = trouble

    private val serverVersion = MutableStateFlow<String?>(null)
    val server: StateFlow<String?> = serverVersion

    private val said = MutableSharedFlow<Said>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val notices: SharedFlow<Said> = said
    fun notify(text: String, undo: (suspend () -> Unit)? = null) = said.tryEmit(Said(text, undo))

    fun restore() {
        if (!device.isLoggedIn.value) return
        scope.launch {
            // In the order they are needed.
            launch { device.token }
            seen(keptAccounts.restore())
            outbox.load()
            board.restore()
            agenda.restore()
            plans.restore()
            inbox.load()
            keptSuggestions.restore()
            keptCategories.restore()
            keptRecent.restore()
        }
    }

    private suspend fun askRecent(): List<Transaction> {
        val first = client.transactions(Filter(), limit = RECENT / 2)
        val next = first.next ?: return first.transactions
        return first.transactions + client.transactions(Filter(), before = next, limit = RECENT / 2).transactions
    }

    private fun seen(at: Long) {
        while (true) {
            val before = link.value
            if (at <= before.seenAt || link.compareAndSet(before, before.copy(seenAt = at))) return
        }
    }

    private fun answered(reached: Boolean) {
        while (true) {
            val before = link.value
            if (before.online == reached) return
            if (link.compareAndSet(before, before.copy(online = reached))) {
                if (reached) sync()
                return
            }
        }
    }

    // Synchronization.

    private val refreshing = Mutex()
    private var running: Job? = null

    /** Sends what is waiting and then asks again: never the other way around, or it would count twice. */
    @Synchronized
    fun sync() {
        if (!device.isLoggedIn.value) return
        val before = running
        // What was already refreshing may not include the last change: it goes on after it.
        running = scope.launch {
            before?.join()
            round()
        }
    }

    private suspend fun round() = refreshing.withLock {
        try {
            val sent = outbox.flush()
            if (sent > 0) notify(if (sent == 1) "1 movimiento enviado" else "${pluralize(sent, "movimiento")} enviados")
            seen(keptAccounts.refresh())
            trouble.value = null
            // Before the rest: nobody pays again what was just sent.
            agenda.refreshFirst()
            round.value++
            untellPaid(app, agenda.reminders())
            // One at a time: the Raspberry has other things to do.
            keptSuggestions.refresh()
            keptCategories.refresh()
            board.refresh(Period.monthOf())
            keptRecent.refresh()
            agenda.refreshRest()
            plans.refresh()
            learn()
            checkVersion()
        } catch (e: ApiError) {
            if (e.code == "no_session") closeHere() else trouble.value = e
        }
    }

    /** A server that does not know it yet, or a failure here, does not stop the rest. */
    private suspend fun learn() {
        try {
            inbox.sync(client::memory)
        } catch (e: ApiError) {
            if (e.code == "no_session") throw e
        }
    }

    private suspend fun checkVersion() {
        serverVersion.value = client.session().version ?: "0.10"
    }

    private var watch: Job? = null
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = check()
    }

    val isOnScreen get() = watch != null

    /** While the app is on screen. */
    fun start() {
        if (watch != null) return
        sync()
        scope.launch { runCatching { Listener.wake(app) } }
        scope.launch {
            // After the first screen, so as not to delay it.
            delay(3_000)
            remindLater()
        }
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

    private fun check() {
        if (!device.isLoggedIn.value) return
        if (!link.value.online) scope.launch { reach() }
        else if (outbox.list.value.any { it.isSendable }) sync()
    }

    /** Any answer is enough: the client notices it. */
    private suspend fun reach() {
        try {
            client.session()
        } catch (_: ApiError) {
        }
    }

    /** Also with the app closed, as soon as there is a network. */
    private fun sendLater() {
        sync()
        val work = OneTimeWorkRequestBuilder<SendWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .setInitialDelay(30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork("outbox", ExistingWorkPolicy.REPLACE, work)
    }

    // The notifications of the banks.

    /** Recorded: it is no longer to be reviewed. Answers what will happen with the next ones, if it was learned. */
    fun settle(notice: String, input: TransactionInput): String? {
        val concept = inbox.settle(notice, input)
        untell(app, notice)
        return concept?.takeIf { it.automatic && canTell(app) }?.let { "Los próximos de ${tidyPlace(it.place)} se guardan solos" }
    }

    private val arriving = Mutex()

    /** What was already explained is recorded and told. The rest waits for the user. */
    suspend fun arrived(key: String, from: BankApp, title: String, text: String, at: Long) = arriving.withLock {
        val n = inbox.add(key, from, title, text, at) ?: return@withLock
        // What is not understood does not interrupt.
        val m = n.movement ?: return@withLock
        val saved = recordKnown(n, m)
        when {
            saved != null -> tellSaved(app, n, m, saved.description, device.hidden.value)
            // With the app on the screen it is already in sight.
            !isOnScreen -> tell(app, n, m, inbox.load().memory.of(m) != null, device.hidden.value)
        }
    }

    private suspend fun recordKnown(n: Notice, m: Movement): TransactionInput? {
        if (inbox.load().memory.of(m)?.automatic != true || !canTell(app)) return null
        // It may have been recorded by hand a moment ago, here or in the web.
        try {
            keptRecent.refresh()
        } catch (_: ApiError) {
        }
        outbox.load()
        // Android may have just started the app for this.
        val (list, kinds) = withTimeoutOrNull(5_000) { accounts.filterNotNull().first() to categories.filterNotNull().first() } ?: return null
        val known = recent.value.orEmpty() + outbox.list.value.filter { !it.discarded }.map { asTransaction(it.input) }
        val input = automaticOf(n, list, kinds, inbox.load().memory, known) ?: return null
        try {
            outbox.record(input)
        } catch (_: ApiError) {
            return null
        }
        inbox.settle(n.id, input)
        sync()
        return input
    }

    /** Learns from what was confirmed, corrected or undone while explaining it. Outlives the screen, which changes with it. */
    fun follow(notice: String, proposals: List<Proposal>) {
        scope.launch {
            arriving.withLock {
                when (val o = outcomeOf(inbox.find(notice) ?: return@withLock, proposals)) {
                    is Outcome.Recorded -> settle(notice, o.input)?.let { notify(it) }
                    Outcome.Reopened -> inbox.reopen(notice)
                    null -> return@withLock
                }
                sync()
            }
        }
    }

    /** It is asked again, as if the place were new. */
    suspend fun undoNotice(id: String) {
        val n = inbox.find(id) ?: return
        val input = n.saved ?: return
        try {
            val saved = client.find(input.id)
            client.delete(saved.id, saved.version)
        } catch (e: ApiError) {
            // Without a connection, or still here: it is taken back when it can be.
            if (e.code != "transaction_not_found" || outbox.list.value.any { it.id == input.id }) outbox.takeBack(input)
        }
        inbox.reopen(id)
        n.movement?.let { tell(app, n, it, isKnown = false, device.hidden.value) }
        sync()
    }

    // The reminders of what has to be paid.

    /** Each morning, also with the app closed. */
    fun remindLater() {
        if (device.isLoggedIn.value && device.reminds.value && canRemind(app)) remindLater(app) else stopReminding(app)
    }

    /** Without a connection, with what was known the last time. */
    suspend fun remind() {
        outbox.load()
        agenda.restoreFirst()
        try {
            withTimeoutOrNull(30_000) { agenda.refreshFirst() }
        } catch (e: ApiError) {
            if (e.code == "no_session") return closeHere()
        }
        tellDues(app, agenda.reminders(), device.hidden.value)
    }

    // Session.

    suspend fun logIn(address: String, password: String, name: String) {
        device.logIn(address, client.login(address, password, name))
        link.value = Connection()
        sync()
    }

    suspend fun logOut() {
        try {
            client.logout()
        } catch (e: ApiError) {
            if (e.code != "no_session") throw e
        }
        device.clearPin()
        closeHere()
    }

    /** Without the PIN: only the password lets in again. It also works without a connection. */
    suspend fun leave() {
        try {
            client.logout()
        } catch (_: ApiError) {
        }
        device.clearPin()
        closeHere()
    }

    /** Closed here, expired or revoked: nothing stays on the phone except what is waiting to be sent. */
    private fun closeHere() {
        device.logOut()
        kept.forEach { it.forget() }
        board.forget()
        agenda.forget()
        plans.forget()
        importing.leave()
        stopReminding(app)
        store.forgetSaved()
        inbox.forgetAll()
        untellAll(app)
        trouble.value = null
        link.value = Connection()
    }

    fun forgetIfClosed(e: ApiError) {
        if (e.code == "no_session" && device.isLoggedIn.value) scope.launch { closeHere() }
    }

    /** Runs something that writes, shows why if it fails and refreshes everything. Outlives the screen that asked for it. */
    fun act(done: (String?) -> Unit = {}, f: suspend () -> Unit) {
        scope.launch {
            val error = try {
                f()
                null
            } catch (e: ApiError) {
                forgetIfClosed(e)
                e.message
            }
            if (error != null) notify(error)
            launch(Dispatchers.Main) { done(error) }
            sync()
        }
    }
}

class SendWorker(context: android.content.Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val keel = (applicationContext as KeelApp).keel
        // Without a session it waits until the user gets in again.
        if (!keel.device.isLoggedIn.value) return Result.success()
        keel.outbox.flush()
        return if (keel.outbox.list.value.any { it.isSendable }) Result.retry() else Result.success()
    }
}

/** What to tell when the app and the server are not from the same release. */
fun mismatch(app: String, server: String?): String? {
    fun release(v: String) = v.split(".").let { (it.getOrNull(0)?.toIntOrNull() ?: 0) * 1000 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    val (here, there) = release(app) to release(server ?: return null)
    return when {
        here > there -> "El servidor tiene una versión anterior a la app ($server). Actualízalo para que todo funcione."
        here < there -> "Hay una versión nueva de la app ($server)."
        else -> null
    }
}
