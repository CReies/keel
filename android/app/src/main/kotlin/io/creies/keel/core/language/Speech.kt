package io.creies.keel.core.language

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.LocaleList
import io.creies.keel.core.network.json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What only the server says, and the names of its first categories. */
private val OF_THE_SERVER = setOf("server.json", "categories.json")
private const val PLURALS = "plurals.json"

private fun Configuration.language() = languageFor(List(locales.size()) { locales[it].language })

/**
 * Reads the language of this phone, before anything is written. Android keeps the one chosen for Keel, and shows it in
 * its own settings. Spanish is already in the code: there is nothing to read. It is also what whoever [wasHere] before
 * there was a choice goes on with.
 */
fun loadLanguage(context: Context, wasHere: Boolean) {
    val decided = isLanguageChosen(context)
    if (wasHere && !decided) return choose(context, Language.Es)
    val chosen = context.resources.configuration.language()
    // Kept from the first time: later on, whoever is new would look like one of those from before.
    if (!decided) choose(context, chosen)
    if (chosen != Language.Es) speak(chosen, readCatalog(context, chosen))
}

private fun readCatalog(context: Context, l: Language): Catalog {
    fun read(file: String): JsonObject = context.assets.open("${l.code}/$file").bufferedReader().use { json.parseToJsonElement(it.readText()).jsonObject }
    val parts = context.assets.list(l.code).orEmpty().filter { it !in OF_THE_SERVER && it != PLURALS }
    return Catalog(
        texts = buildMap { parts.forEach { file -> read(file).forEach { (text, said) -> put(text, said.jsonPrimitive.content) } } },
        plurals = read(PLURALS).mapValues { (_, forms) -> forms.jsonObject.mapValues { it.value.jsonPrimitive.content } },
    )
}

/** Whether something was chosen for Keel, here or in the settings of Android. */
fun isLanguageChosen(context: Context) = !context.getSystemService(LocaleManager::class.java).applicationLocales.isEmpty

/** Android tells the app that its language changed, and [follow] does the rest. */
fun choose(context: Context, l: Language) {
    val manager = context.getSystemService(LocaleManager::class.java)
    val phone = manager.systemLocales
    // The one of the phone also says the country, which is what is proposed to whoever starts.
    val own = List(phone.size()) { phone[it] }.find { it.language == l.code }
    manager.applicationLocales = LocaleList(own ?: l.locale)
}

/** Starts Keel again if it is written in another language. What was waiting to be sent is already kept. */
fun follow(context: Context, configuration: Configuration) {
    if (configuration.language() == language) return
    val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return
    context.startActivity(Intent.makeRestartActivityTask(open))
    Runtime.getRuntime().exit(0)
}
