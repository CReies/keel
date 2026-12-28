package io.creies.keel.region.data

import io.creies.keel.core.format.Region
import io.creies.keel.core.format.RegionView
import io.creies.keel.core.network.Http
import io.creies.keel.region.domain.RegionOptions
import java.net.URLEncoder
import java.util.Locale
import java.util.TimeZone

class RegionApi(private val http: Http) {
    suspend fun region(): RegionView = http.get(RegionView.serializer(), "/region")

    suspend fun save(r: Region): RegionView = http.write(RegionView.serializer(), "PUT", "/region", Region.serializer(), r)

    /** What there is to choose from, and what fits this phone. */
    suspend fun options(): RegionOptions {
        fun coded(text: String) = URLEncoder.encode(text, "UTF-8")
        return http.get(RegionOptions.serializer(), "/region/options?zone=${coded(TimeZone.getDefault().id)}&language=${coded(Locale.getDefault().toLanguageTag())}")
    }
}
