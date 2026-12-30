package io.creies.keel.region.ui

import io.creies.keel.core.format.Region
import io.creies.keel.core.language.tr
import io.creies.keel.region.domain.CountryOption
import io.creies.keel.region.domain.RegionForm
import io.creies.keel.region.domain.RegionReading
import io.creies.keel.region.domain.formOf
import io.creies.keel.region.domain.of
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.Tools

class RegionViewModel(opened: Region, private val countries: List<CountryOption>, tools: Tools, draft: String?, private val send: suspend (Region) -> Unit) :
    FormModel<RegionForm, RegionReading>(tools, RegionForm.serializer(), draft, { formOf(opened) }) {
    init {
        follow()
    }

    override fun read(form: RegionForm) = RegionReading(form)

    /** The one of the country, which may not be the main one of the person. */
    val taxedIn get() = countries.find { it.region.country == form.country }?.region?.currency ?: form.currency

    fun choose(country: String?) = edit { of(country, countries) }

    fun save() {
        val read = state.value.read
        submit.save(read.isReady) {
            send(read.region())
            notices.say(tr("País y moneda guardados"))
        }
    }
}
