package io.creies.keel.plugins.domain

import io.creies.keel.banker.domain.KeyState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What teaches Keel to read the files of a bank or a platform, or to know a price. As in `web/src/api/types`. */
@Serializable
data class Plugin(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val source: PluginSource,
    val products: List<PluginProduct>,
    /** For the notifications of the app of the bank. */
    val notices: List<NoticeRules>,
    /** Names of the platforms whose statements it reads. */
    val platforms: List<String> = emptyList(),
    /** If it says how to ask for them. */
    val prices: PluginPrices? = null,
)

@Serializable
data class PluginPrices(
    /** The only ones that Keel asks for it. */
    val sites: List<String>,
    /** A code that works, to show how they are written. */
    val example: String,
    val key: PluginKey? = null,
)

/** What a site asks for to answer. It is never seen again once saved. */
@Serializable
data class PluginKey(val label: String, val state: KeyState)

@Serializable
enum class PluginSource {
    @SerialName("official") Official,
    @SerialName("file") File,
}

@Serializable
data class PluginProduct(val code: String, val name: String)

/** How to tell apart the notifications that the app of a bank shows. */
@Serializable
data class NoticeRules(
    /** Of its package. */
    val app: String,
    val label: String,
    /** The first one that fits wins. */
    val rules: List<NoticeRule>,
    /** What fits in no rule does not matter. */
    @SerialName("ignores_rest") val ignoresRest: Boolean,
)

@Serializable
data class NoticeRule(val says: List<String>, val source: String)

@Serializable
data class Plugins(val installed: List<Plugin>, /** This person imported statements that no installed plugin can read any more. */ val missing: Boolean)

/** One of the official list. */
@Serializable
data class OfferedPlugin(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    /** The version there is, if it is installed. */
    val installed: String?,
    /** The one of the list is newer. */
    val update: Boolean,
    /** It reads statements like the ones this person already imported, and it is not installed. */
    val used: Boolean,
    /** It is given files to read. */
    val statements: Boolean = true,
    /** Every site it asks for prices. */
    val sites: List<String> = emptyList(),
    /** Keel does not ask these yet. */
    @SerialName("new_sites") val newSites: List<String> = emptyList(),
)

/** What would be installed from a file, and the version it would replace. */
@Serializable
data class PluginPreview(val plugin: Plugin, val replaces: String?, /** Keel does not ask these yet. */ @SerialName("new_sites") val newSites: List<String> = emptyList())
