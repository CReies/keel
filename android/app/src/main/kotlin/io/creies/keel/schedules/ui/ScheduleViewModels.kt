package io.creies.keel.schedules.ui

import io.creies.keel.accounts.domain.Account
import io.creies.keel.categories.domain.Category
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleData
import io.creies.keel.schedules.domain.ScheduleForm
import io.creies.keel.schedules.domain.ScheduleList
import io.creies.keel.schedules.domain.ScheduleReading
import io.creies.keel.schedules.domain.ScheduleStatus
import io.creies.keel.schedules.domain.formOf
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Submit
import io.creies.keel.session.form.Tools
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.transactions.domain.Suggestions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class ScheduleViewModel(tools: Tools, private val remove: suspend (Schedule) -> Unit, private val change: suspend (Schedule, ScheduleStatus) -> Unit) : PageModel(tools) {
    fun delete(s: Schedule) = tasks.run(DELETE) {
        remove(s)
        notices.say(tr("{name} eliminado", "name" to s.name))
    }

    fun setStatus(s: Schedule, status: ScheduleStatus) = tasks.run("status") { change(s, status) }
}

class PriceViewModel(tools: Tools, private val change: suspend (Schedule, Long, String) -> Unit) : ScreenModel() {
    private val notices = tools.notices
    val submit = Submit(tools.writer)

    fun save(schedule: Schedule, amount: Long?, from: String) = submit.save(amount != null) {
        change(schedule, amount!!, from)
        notices.say(tr("Monto cambiado"))
    }
}

class ScheduleState(val schedule: Schedule?, val details: ScheduleReading, val loaded: Boolean)

class EditScheduleViewModel(
    private val place: Place.EditSchedule, private val schedules: StateFlow<ScheduleList?>,
    accounts: Flow<List<Account>?>, private val categories: StateFlow<List<Category>?>, private val suggestions: StateFlow<Suggestions?>,
    tools: Tools, draft: String?, private val send: suspend (Schedule?, String, ScheduleData, Long?) -> Unit,
) : FormModel<ScheduleForm, ScheduleState>(tools, ScheduleForm.serializer(), draft, { formOf(before(place, schedules.value), today()) }) {
    private val accounts = accounts.whileOpen()

    init {
        follow(schedules, this.accounts, categories, suggestions)
    }

    override fun read(form: ScheduleForm): ScheduleState {
        val s = before(place, schedules.value)
        val all = accounts.value
        return ScheduleState(s, ScheduleReading(form, s, all.orEmpty(), categories.value.orEmpty(), suggestions.value), all != null)
    }

    fun save() {
        val now = state.value.read
        val read = now.details
        submit.save(read.isReady && (place.isNew || now.schedule != null)) {
            val data = read.data()
            send(now.schedule, place.id, data, read.amount)
            notices.say(if (place.isNew) tr("{name} programado", "name" to data.name) else tr("Programado guardado"))
        }
    }
}

private fun before(place: Place.EditSchedule, list: ScheduleList?) = if (place.isNew) null else list?.schedules?.find { it.id == place.id }
