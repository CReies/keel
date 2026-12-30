package io.creies.keel.session

import io.creies.keel.KeelApp
import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.withQueued
import io.creies.keel.bank.Listener
import io.creies.keel.bank.data.BankNotices
import io.creies.keel.bank.data.Inbox
import io.creies.keel.bank.domain.Desk
import io.creies.keel.bank.untellAll
import io.creies.keel.banker.data.SentFiles
import io.creies.keel.budgets.data.Budgets
import io.creies.keel.categories.data.Categories
import io.creies.keel.categories.data.CategoriesApi
import io.creies.keel.companion.data.Companions
import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.Store
import io.creies.keel.core.files.forgetAttached
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.Credentials
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.closes
import io.creies.keel.goals.data.Goals
import io.creies.keel.importing.data.Importing
import io.creies.keel.investments.data.Investments
import io.creies.keel.language.data.Languages
import io.creies.keel.loans.data.Loans
import io.creies.keel.look.data.Dresser
import io.creies.keel.look.data.Wardrobe
import io.creies.keel.panel.data.Board
import io.creies.keel.people.data.Access
import io.creies.keel.people.domain.Person
import io.creies.keel.region.data.RegionShelf
import io.creies.keel.region.data.Regions
import io.creies.keel.schedules.data.Agenda
import io.creies.keel.schedules.data.DueReminders
import io.creies.keel.schedules.stopReminding
import io.creies.keel.sendLater
import io.creies.keel.session.form.Tools
import io.creies.keel.session.form.Writer
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.Screens
import io.creies.keel.session.server.Connection
import io.creies.keel.session.server.Pass
import io.creies.keel.session.server.SessionApis
import io.creies.keel.session.server.Sync
import io.creies.keel.settings.data.StartOver
import io.creies.keel.settings.data.startOverIfReady
import io.creies.keel.transactions.data.FileQueue
import io.creies.keel.transactions.data.NewFile
import io.creies.keel.transactions.data.Outbox
import io.creies.keel.transactions.data.bring
import io.creies.keel.transactions.domain.FileView
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.RECENT
import io.creies.keel.transactions.domain.Suggestions
import io.creies.keel.transactions.domain.Transaction
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer

/** Nobody is in yet: only where Keel is may be known. */
private object Nobody : Credentials {
    override val address = null
    override val token = null
    override val user = null
}

/** The pieces of the app for one session, and what keeps it up to date. Without a [pass], it only lets someone in. */
class Session(private val app: KeelApp, private val pass: Pass?, greeting: String? = null) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val device = app.device

    /** Whether someone got in. [isIn] also says that it has not ended. */
    val hasSession = pass != null
    val isIn get() = hasSession && scope.isActive

    /** Restore screens for the same session, but never restore a form from before starting over. */
    val key = if (pass == null) "nobody" else "${pass.user ?: "first"} ${device.readsSince}"
    val person: StateFlow<Person?> = pass?.person ?: MutableStateFlow(null)
    val user get() = pass?.user
    val address get() = pass?.address ?: device.address

    /** Of a notification or an old button: whether it is still for who is in. */
    fun isOwn(owner: String?) = if (owner.isNullOrEmpty()) pass != null && person.value?.admin != false else owner == pass?.user

    val notices = Notices(greeting)
    val connection = Connection(app, scope, onBack = { sync.start() }, check = ::check)
    val writer = Writer(scope, notices, onFailure = ::forgetIfClosed, onDone = { sync.start() })
    val tools = Tools(connection.state, writer, notices)

    private val http = Http(pass ?: Nobody, onAnswer = connection::answered)
    val client = SessionApis(http)
    private val store = Store(app.file, pass?.person?.value)
    // No new entry or attachment can slip in between the final check and starting over.
    private val queueDoor = Mutex()
    private val loadedQueues = MutableStateFlow(false)
    val queuesReady: StateFlow<Boolean> = loadedQueues
    val outbox: Outbox = Outbox(client.transactions, client.schedules, store, isOnline = { connection.state.value.online }, onQueued = ::send, onSent = { agenda.arrived(it) }, door = queueDoor)

    /** The photos and documents of the transactions, on their way to Keel. */
    val files = FileQueue(
        client.transactions, store, File(app.filesDir, "files"), isWaiting = { id -> outbox.list.value.any { it.id == id } }, door = queueDoor,
        onRejected = { name, why -> notices.say(tr("No se pudo adjuntar {name}. {message}", "name" to name, "message" to why.message)) },
    )
    val hasToSend get() = outbox.list.value.any { it.isSendable } || files.isSendable

    /** Read at once, and not with the rest: the first screen already looks like this. */
    val wardrobe = Wardrobe(device.look(pass), keep = { if (pass != null) device.keepLook(pass, it) }, ask = client.look::look)
    val dresser = Dresser(wardrobe, this)

    /** Also at once: every amount and date is written with it. */
    val regions = RegionShelf(app, pass?.user).let { Regions(if (pass == null) null else it.read(), it::write, client.region) }

    val languages = Languages(app, client.language)

    internal val keptAccounts = Kept(store, "accounts", ListSerializer(Account.serializer())) { client.accounts.accounts() }
    internal val keptSuggestions = Kept(store, "suggestions", Suggestions.serializer()) { client.transactions.suggestions() }
    internal val keptRecent = Kept(store, "recent", ListSerializer(Transaction.serializer()), ::askRecent)
    val categories = Categories(store, CategoriesApi(http))
    val companions = Companions(store, http)

    val board = Board(store, client.panel)
    val agenda: Agenda = Agenda(store, client.schedules, client.cards, client.transactions, outbox.list, scope)
    val goals = Goals(store, client.goals)
    val loans = Loans(store, client.loans)
    val budgets = Budgets(store, client.budgets)
    val investments = Investments(store, client.investments, client.rates)
    val sentFiles = SentFiles()
    val importing = Importing(client.imports, scope)
    val inbox = Inbox(read = { store.read("desk", Desk.serializer())?.first }, write = { store.write("desk", Desk.serializer(), it, System.currentTimeMillis()) })

    /** With what is still to be sent already in their balances. `null` while there is nothing to show. */
    val accounts: Flow<List<Account>?> = combine(keptAccounts.value, outbox.list) { list, queued -> list?.let { withQueued(it, queued, today()) } }
    val suggestions: StateFlow<Suggestions?> = keptSuggestions.value
    val recent: StateFlow<List<Transaction>?> = keptRecent.value

    val sync: Sync = Sync(app, this)
    val bank = BankNotices(app, this)
    val reminders = DueReminders(app, this)

    /** What the open screens show. */
    val screens = Screens()

    fun restore() {
        if (pass == null) return
        scope.launch {
            // In the order they are needed.
            launch { pass.token }
            connection.seen(keptAccounts.restore())
            outbox.load()
            files.load()
            loadedQueues.value = true
            board.restore()
            agenda.restore()
            goals.restore()
            loans.restore()
            budgets.restore()
            investments.restore()
            inbox.load()
            keptSuggestions.restore()
            categories.restore()
            companions.restore()
            keptRecent.restore()
        }
    }

    private suspend fun askRecent(): List<Transaction> {
        val first = client.transactions.transactions(Filter(), limit = RECENT / 2)
        val next = first.next ?: return first.transactions
        return first.transactions + client.transactions.transactions(Filter(), before = next, limit = RECENT / 2).transactions
    }

    /** Its name may have changed. Of a session from when there was a single user, only now is it known who that was. */
    fun know(p: Person) {
        if (pass == null || p == pass.person.value) return
        if (pass.user != null && pass.user != p.id) throw ApiError(ErrorDetail("other_user"))
        device.know(pass, p)
        store.belongsTo(p)
    }

    /** While the app is on screen. */
    fun start() {
        if (connection.isWatched || !isIn) return
        sync.start()
        scope.launch { runCatching { Listener.wake(app) } }
        scope.launch {
            // After the first screen, so as not to delay it.
            delay(3_000)
            reminders.later()
        }
        connection.watch()
    }

    fun stop() = connection.stop()

    private fun check() {
        if (!connection.state.value.online) scope.launch { reach() }
        else if (hasToSend) sync.start()
        else if (wardrobe.isWaiting) dresser.dressSoon()
    }

    /** Any answer is enough: the client notices it. */
    private suspend fun reach() {
        try {
            client.session.session()
        } catch (_: ApiError) {
        }
    }

    private fun send() {
        sync.start()
        sendLater(app)
    }

    suspend fun bring(file: FileView) = http.bring(app, file)

    /** What was attached to a transaction that is already saved, or taken away from it. */
    fun changeFiles(transaction: String, added: List<NewFile>, removed: List<String>) {
        if (added.isEmpty() && removed.isEmpty()) return
        scope.launch {
            try {
                files.change(transaction, added, removed)
            } catch (e: ApiError) {
                forgetIfClosed(e)
                notices.say(tr("El movimiento se guardó, pero no el cambio de sus adjuntos. {message}", "message" to e.message))
            }
            if (files.isSendable) send() else sync.start()
        }
    }

    val startOver = StartOver { removeData() }

    private fun removeData() {
        writer.act(done = { startOver.failed() }) {
            queueDoor.withLock {
                if (pass == null || !isIn || !loadedQueues.value) return@withLock
                startOverIfReady(connection.state.value.online, store.all(), store.files(), client.backups::startOver) {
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
            client.session.logout()
        } catch (e: ApiError) {
            if (!e.closes) throw e
        }
        closeHere()
        device.clearPin()
    }

    /** Without the PIN: only the password lets in again. It also works without a connection. */
    suspend fun leave() {
        try {
            client.session.logout()
        } catch (_: ApiError) {
        }
        closeHere()
        device.clearPin()
    }

    fun closeHere() = app.leave(this)

    /** Closed here, expired or revoked: nothing stays on the phone except what is waiting to be sent. */
    fun close() {
        stop()
        scope.cancel()
        keptAccounts.forget()
        categories.forget()
        companions.forget()
        keptSuggestions.forget()
        keptRecent.forget()
        board.forget()
        agenda.forget()
        goals.forget()
        loans.forget()
        budgets.forget()
        investments.forget()
        sentFiles.close()
        importing.leave()
        regions.close()
        stopReminding(app)
        store.close()
        inbox.forgetAll()
        untellAll(app)
        forgetAttached(app)
        app.mainExecutor.execute(screens::clear)
    }

    fun forgetIfClosed(e: ApiError) {
        if (e.closes) scope.launch { closeHere() }
    }
}
