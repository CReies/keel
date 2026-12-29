package io.creies.keel.region.domain

import io.creies.keel.core.format.Region
import kotlinx.serialization.Serializable

/** What a country brings, to fill everything in at once. */
@Serializable
data class CountryOption(val region: Region, val zones: List<String>)

@Serializable
data class RegionOptions(/** What fits the phone that asks. */ val proposal: Region, val countries: List<CountryOption>)
