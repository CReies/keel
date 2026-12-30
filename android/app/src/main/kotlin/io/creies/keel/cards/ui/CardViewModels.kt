package io.creies.keel.cards.ui

import io.creies.keel.cards.domain.CardSettings
import io.creies.keel.cards.domain.SettingsForm
import io.creies.keel.cards.domain.SettingsReading
import io.creies.keel.cards.domain.Simulation
import io.creies.keel.cards.domain.StatementInput
import io.creies.keel.cards.domain.formOf
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.Submit
import io.creies.keel.session.form.Tools
import io.creies.keel.session.screen.ScreenModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class ConfigureViewModel(
    private val before: CardSettings?, tools: Tools, draft: String?, private val send: suspend (CardSettings) -> Unit,
) : FormModel<SettingsForm, SettingsReading>(tools, SettingsForm.serializer(), draft, { formOf(before) }) {
    init {
        follow()
    }

    override fun read(form: SettingsForm) = SettingsReading(form, before)

    fun save() {
        val read = state.value.read
        submit.save(read.isReady) {
            send(read.input())
            notices.say(tr("Tarjeta guardada"))
        }
    }
}

class StatementViewModel(tools: Tools, private val send: suspend (StatementInput?) -> Unit) : ScreenModel() {
    val submit = Submit(tools.writer)
    private val notices = tools.notices

    fun save(input: StatementInput?) = submit.save(input != null) {
        send(input!!)
        notices.say(tr("Valores del extracto guardados"))
    }

    fun remove() = submit.save(true) {
        send(null)
        notices.say(tr("Valores del extracto quitados"))
    }
}

data class SimulationState(val result: Simulation? = null, val error: String? = null)

class SimulatorViewModel(
    private val simulate: suspend (Long, String, String?) -> Simulation,
    private val onFailure: (ApiError) -> Unit,
) : ScreenModel() {
    private val current = MutableStateFlow(SimulationState())
    val state: StateFlow<SimulationState> = current

    suspend fun ask(amount: Long, date: String, target: String?) {
        // While it is typed. Leaving the page or changing a field cancels this request.
        delay(300)
        try {
            current.value = SimulationState(simulate(amount, date, target))
        } catch (e: ApiError) {
            onFailure(e)
            current.value = current.value.copy(error = e.message)
        }
    }
}
