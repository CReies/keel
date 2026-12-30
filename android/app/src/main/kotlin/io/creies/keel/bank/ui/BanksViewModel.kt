package io.creies.keel.bank.ui

import androidx.lifecycle.viewModelScope
import io.creies.keel.accounts.domain.Account
import io.creies.keel.bank.data.Inbox
import io.creies.keel.bank.data.InstalledApp
import io.creies.keel.bank.domain.BankApp
import io.creies.keel.bank.domain.BankForm
import io.creies.keel.bank.domain.formOf
import io.creies.keel.bank.domain.newBank
import io.creies.keel.bank.domain.on
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.json
import io.creies.keel.plugins.data.PluginsApi
import io.creies.keel.plugins.domain.NoticeRules
import io.creies.keel.session.Device
import io.creies.keel.session.form.Submit
import io.creies.keel.session.form.Tools
import io.creies.keel.session.screen.ScreenModel
import java.text.Normalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which apps of the phone are read. */
class BanksViewModel(private val device: Device, private val plugins: PluginsApi, ask: suspend () -> List<InstalledApp>) : ScreenModel() {
    val banks = device.banks
    private var said = emptyList<NoticeRules>()
    private val found = MutableStateFlow<List<InstalledApp>?>(null)

    /** `null` until Android answers. */
    val apps: StateFlow<List<InstalledApp>?> = found

    init {
        viewModelScope.launch { found.value = ask() }
    }

    /** Without a connection there are none, and they are written by hand. */
    suspend fun learn() {
        said = plugins.plugins().installed.flatMap { it.notices }
    }

    fun read(app: InstalledApp, on: Boolean) {
        val known = banks.value.find { it.id == app.id }
        device.setBank((known ?: newBank(app.id, app.label, banks.value, said)).copy(reads = on))
    }
}

/** Without accents: whoever looks for «itau» finds «Itaú». */
fun List<InstalledApp>.called(text: String): List<InstalledApp> {
    fun plain(t: String) = Normalizer.normalize(t.trim(), Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "")
    return if (text.isBlank()) this else filter { plain(it.label).contains(plain(text), ignoreCase = true) }
}

/** Which account each notification of an app belongs to. Everything is kept here: it needs no connection. */
class EditBankViewModel(private val app: BankApp, accounts: List<Account>, private val inbox: Inbox, private val device: Device, private val tools: Tools, draft: String?) : ScreenModel() {
    val submit = Submit(tools.writer)
    private val typed = MutableStateFlow(
        draft?.let { runCatching { json.decodeFromString(BankForm.serializer(), it) }.getOrNull() } ?: formOf(app, accounts, inbox.load().memory),
    )
    val form: StateFlow<BankForm> = typed

    override fun draft() = json.encodeToString(BankForm.serializer(), typed.value)

    fun edit(change: BankForm.() -> BankForm) = typed.update(change)

    fun save() {
        val form = typed.value
        submit.save(form.isReady) {
            val now = form.on(app, device.banks.value)
            device.setBank(now)
            now.rules.zip(form.rules).forEach { (rule, r) -> r.account?.let { inbox.match(rule.source, it) } }
            if (!now.ignoresRest) form.rest?.let { inbox.match(now.label, it) }
            inbox.reread(now)
            tools.notices.say(tr("Avisos de {label} guardados", "label" to now.label))
        }
    }
}
