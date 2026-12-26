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
import io.creies.keel.api.LookPiece
import io.creies.keel.api.Access
import io.creies.keel.api.Account
import io.creies.keel.api.ApiError
import io.creies.keel.api.Category
import io.creies.keel.api.Client
import io.creies.keel.api.Credentials
import io.creies.keel.api.ErrorDetail
import io.creies.keel.api.Filter
import io.creies.keel.api.Person
import io.creies.keel.api.Proposal
import io.creies.keel.api.Suggestions
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.closes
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
import io.creies.keel.offline.Wardrobe
import io.creies.keel.offline.Database
import io.creies.keel.offline.FileQueue
import io.creies.keel.offline.Kept
import io.creies.keel.offline.NewFile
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
import io.creies.keel.settings.StartOver
import io.creies.keel.settings.startOverIfReady
import io.creies.keel.shared.Device
import io.creies.keel.shared.Pass
import io.creies.keel.shared.forgetAttached
import io.creies.keel.shared.pluralize
import io.creies.keel.shared.today
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer

class KeelApp : Application(), Configuration.Provider {
    val device by lazy { Device(this) }
    internal val file by lazy { Database(this) }
    private val current by lazy { MutableStateFlow(Keel(this, device.pass())) }

    /** The one of who is in. Each session has its own, and nothing goes from one to another. */
    val keels: StateFlow<Keel> get() = current
    val keel get() = current.value
    private var isOnScreen = false

    /** Started only when something has to wait or, for the reminders, once the first screen is there. */
    override val workManagerConfiguration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        // Read ahead: when the first screen asks for them they are already there.
        keel.restore()
    }

    @Synchronized
    fun show() {
        isOnScreen = true
        keel.start()
    }

    @Synchronized
    fun hide() {
        isOnScreen = false
        keel.stop()
    }

    /** `greeting` is told on the first screen. */
    @Synchronized
    fun enter(e: Access, greeting: String? = null) = replace(Keel(this, device.logIn(e), greeting))

    /** What was left running from a session that already ended does not close the next one. */
    @Synchronized
    fun leave(k: Keel) {
        if (k !== keel) return
        device.logOut(k.wardrobe.look.value)
        replace(Keel(this, null))
    }

    /** Discard the old screens, local data and background work, keeping the same credentials and preferences. */
    @Synchronized
    fun startedOver(k: Keel, pass: Pass) {
        if (k !== keel) return
        device.forgetEarlierNotices()
        val next = Keel(this, pass, "Todo eliminado")
        replace(next)
        if (!isOnScreen) {
            next.sync()
            next.remindLater()
        }
        restyleWidgets(this, device.widgetStyle.value)
    }

    private fun replace(next: Keel) {
        keel.close()
        current.value = next
        next.restore()
        if (isOnScreen) next.start()
    }
}

/** A line at the bottom of the screen, with a way back if there is one. */
class Said(val text: String, val undo: (suspend () -> Unit)? = null)

/** Whether Keel answers. The phone may have a network and still not reach it. */
data class Connection(val online: Boolean = true, /** When what is seen was asked, in milliseconds. */ val seenAt: Long = 0)

private const val EVERY = 15_000L

/** Nobody is in yet: only where Keel is may be known. */
private object Nobody : Credentials {
    override val address = null
    override val token = null
    override val user = null
}

/** The pieces of the app for one session, and what keeps it up to date. Without a [pass], it only lets someone in. */
class Keel(private val app: KeelApp, private val pass: Pass?, /** Told once, on the first screen. */ var greeting: String? = null) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val device = app.device

    /** Whether someone got in. [isIn] also says that it has not ended. */
    val hasSession = pass != null
    val isIn get() = hasSession && scope.isActive

    /** Restore screens for the same session, but never restore a form from before starting over. */
    val key = if (pass == null) "nobody" else "${pass.user ?: "first"} ${device.readsSince}"
    val person: StateFlow<Person?> = pass?.person ?: MutableStateFlow(null)
    val address get() = pass?.address ?: device.address

    /** Of a notification or an old button: whether it is still for who is in. */
    fun isOwn(owner: String?) = if (owner.isNullOrEmpty()) pass != null && person.value?.admin != false else owner == pass?.user

    private val link = MutableStateFlow(Connection())
    val connection: StateFlow<Connection> = link

    val client = Client(pass ?: Nobody, onAnswer = ::answered)
    private val store = Store(app.file, pass?.person?.value)
    // No new entry or attachment can slip in between the final check and starting over.
    private val queueDoor = Mutex()
    private val loadedQueues = MutableStateFlow(false)
    val queuesReady: StateFlow<Boolean> = loadedQueues
    val outbox: Outbox = Outbox(client, client, store, isOnline = { link.value.online }, onQueued = ::sendLater, onSent = { agenda.arrived(it) }, door = queueDoor)

    /** The photos and documents of the transactions, on their way to Keel. */
    val files = FileQueue(
        client, store, File(app.filesDir, "files"), isWaiting = { id -> outbox.list.value.any { it.id == id } }, door = queueDoor,
        onRejected = { name, why -> notify("No se pudo adjuntar $name. ${why.message}") },
    )
    val hasToSend get() = outbox.list.value.any { it.isSendable } || files.isSendable

    /** Read at once, and not with the rest: the first screen already looks like this. */
    val wardrobe = Wardrobe(device.look(pass), keep = { if (pass != null) device.keepLook(pass, it) }, ask = client::look)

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
        if (pass == null) return
        scope.launch {
            // In the order they are needed.
            launch { pass.token }
            seen(keptAccounts.restore())
            outbox.load()
            files.load()
            loadedQueues.value = true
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
        if (!isIn) return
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
            dress()
            // After the amounts: a photo may take a while.
            if (files.flush() > 0) round.value++
            // One at a time: the server may be a small machine.
            keptSuggestions.refresh()
            keptCategories.refresh()
            board.refresh(Period.monthOf())
            keptRecent.refresh()
            agenda.refreshRest()
            plans.refresh()
            learn()
            checkSession()
        } catch (e: ApiError) {
            if (e.closes) closeHere() else trouble.value = e
        }
    }

    /** A server that does not know it yet, or a failure here, does not stop the rest. */
    private suspend fun apart(f: suspend () -> Unit) {
        try {
            f()
        } catch (e: ApiError) {
            if (e.closes) throw e
        }
    }

    private suspend fun learn() = apart { inbox.sync(client::memory) }
    private suspend fun dress() = apart { wardrobe.sync() }

    private fun dressSoon() {
        if (!isIn) return
        scope.launch {
            try {
                dress()
            } catch (_: ApiError) {
                closeHere()
            }
        }
    }

    fun changeLook(pieces: Map<String, LookPiece?>) {
        wardrobe.change(pieces)
        dressSoon()
    }

    fun followLook(sync: Boolean) {
        wardrobe.follow(sync)
        dressSoon()
    }

    private suspend fun checkSession() {
        val s = client.session()
        serverVersion.value = s.version ?: "0.10"
        s.user?.let(::know)
    }

    /** Its name may have changed. Of a session from when there was a single user, only now is it known who that was. */
    fun know(p: Person) {
        if (pass == null || p == pass.person.value) return
        if (pass.user != null && pass.user != p.id) throw ApiError(ErrorDetail("other_user"))
        device.know(pass, p)
        store.belongsTo(p)
    }

    private var watch: Job? = null
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = check()
    }

    val isOnScreen get() = watch != null

    /** While the app is on screen. */
    fun start() {
        if (watch != null || !isIn) return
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
        if (!link.value.online) scope.launch { reach() }
        else if (hasToSend) sync()
        else if (wardrobe.isWaiting) dressSoon()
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

    /** What was attached to a transaction that is already saved, or taken away from it. */
    fun changeFiles(transaction: String, added: List<NewFile>, removed: List<String>) {
        if (added.isEmpty() && removed.isEmpty()) return
        scope.launch {
            try {
                files.change(transaction, added, removed)
            } catch (e: ApiError) {
                forgetIfClosed(e)
                notify("El movimiento se guardó, pero no el cambio de sus adjuntos. ${e.message}")
            }
            if (files.isSendable) sendLater() else sync()
        }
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
            // Whoever is in now has nothing to do with it.
            !isIn -> return@withLock
            saved != null -> tellSaved(app, n, m, saved.description, device.hidden.value, pass?.user)
            // With the app on the screen it is already in sight.
            !isOnScreen -> tell(app, n, m, inbox.load().memory.of(m) != null, device.hidden.value, pass?.user)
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
        n.movement?.let { tell(app, n, it, isKnown = false, device.hidden.value, pass?.user) }
        sync()
    }

    // The reminders of what has to be paid.

    /** Each morning, also with the app closed. */
    fun remindLater() {
        if (isIn && device.reminds.value && canRemind(app)) remindLater(app) else stopReminding(app)
    }

    /** Without a connection, with what was known the last time. */
    suspend fun remind() {
        outbox.load()
        agenda.restoreFirst()
        try {
            withTimeoutOrNull(30_000) { agenda.refreshFirst() }
        } catch (e: ApiError) {
            if (e.closes) return closeHere()
        }
        if (isIn) tellDues(app, agenda.reminders(), device.hidden.value, pass?.user)
    }

    // Session.

    val startOver = StartOver { removeData() }

    private fun removeData() {
        act(done = { startOver.failed() }) {
            queueDoor.withLock {
                if (pass == null || !isIn || !loadedQueues.value) return@withLock
                startOverIfReady(link.value.online, store.all(), store.files(), client::startOver) {
                    app.startedOver(this, pass)
                }
            }
        }
    }

    fun enter(e: Access, greeting: String?) = app.enter(e, greeting)

    /** Of anyone, for the first screen: each one waits for its owner. */
    fun waiting() = app.file.waiting()

    suspend fun logOut() {
        try {
            client.logout()
        } catch (e: ApiError) {
            if (!e.closes) throw e
        }
        closeHere()
        device.clearPin()
    }

    /** Without the PIN: only the password lets in again. It also works without a connection. */
    suspend fun leave() {
        try {
            client.logout()
        } catch (_: ApiError) {
        }
        closeHere()
        device.clearPin()
    }

    private fun closeHere() = app.leave(this)

    /** Closed here, expired or revoked: nothing stays on the phone except what is waiting to be sent. */
    fun close() {
        stop()
        scope.cancel()
        kept.forEach { it.forget() }
        board.forget()
        agenda.forget()
        plans.forget()
        importing.leave()
        stopReminding(app)
        store.close()
        inbox.forgetAll()
        untellAll(app)
        forgetAttached(app)
    }

    fun forgetIfClosed(e: ApiError) {
        if (e.closes) scope.launch { closeHere() }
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
        // Without a session it waits until its owner gets in again.
        if (!keel.isIn) return Result.success()
        keel.outbox.flush()
        keel.files.flush()
        return if (keel.hasToSend) Result.retry() else Result.success()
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
