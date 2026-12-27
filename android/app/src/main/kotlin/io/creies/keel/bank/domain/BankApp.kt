package io.creies.keel.bank.domain

import io.creies.keel.BuildConfig
import java.text.Normalizer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

private val ACCENTS = Regex("""\p{M}+""")
private val SPACES = Regex("""\s+""")

/** Without accents nor capital letters: the bank does not always write it the same. */
private fun plain(text: String) = text.let { Normalizer.normalize(it, Normalizer.Form.NFD) }.replace(ACCENTS, "").replace(SPACES, " ").lowercase()

/** Tells apart the products of a bank by the words of its notifications. */
@Serializable
data class Rule(
    /** Any of them is enough, also as the beginning of a word. */
    val says: List<String>,
    /** The product. Keel remembers its account by this name, so it does not change. */
    val source: String,
) {
    fun isIn(text: String): Boolean {
        val all = plain(text)
        return says.any { w -> w.isNotBlank() && Regex("""(?<!\p{L})${Regex.escape(plain(w.trim()))}""").containsMatchIn(all) }
    }
}

/** An app whose notifications are read. All the others are ignored without looking inside. */
@Serializable
data class BankApp(
    /** Of its package. */
    val id: String,
    val label: String,
    /** The first one that fits wins. */
    val rules: List<Rule> = emptyList(),
    /** What fits in no rule does not matter. Otherwise, it belongs to a product called as the app. */
    val ignoresRest: Boolean = false,
    /** Those that are no longer read keep their rules, in case they are again. */
    val reads: Boolean = true,
) {
    companion object {
        val Nu = BankApp(
            "com.nu.production", "Nu",
            listOf(Rule(listOf("crédito", "cuota"), "Nu crédito"), Rule(listOf("débito", "cuenta nu", "cuenta de ahorros", "tu cuenta", "cajita"), "Nu cuenta")),
        )

        /** Mostly a shop: only what its bank says matters. */
        val Rappi = BankApp(
            "com.grability.rappi", "Rappi",
            listOf("Card", "Pay", "Cuenta").map { Rule(listOf("Rappi$it", "Rappi $it"), "Rappi$it") }, ignoresRest = true,
        )

        /** Those that are read until others are chosen. */
        val Known = listOf(Nu, Rappi)
    }
}

/** The one a notification belongs to, if it is read. The tests post theirs from their own app, which only the test build listens to. */
fun List<BankApp>.of(id: String): BankApp? {
    val chosen = find { it.id == id }
    if (chosen == null && BuildConfig.TEST_NOTICES.isNotEmpty() && id == BuildConfig.TEST_NOTICES) return BankApp.Rappi
    return chosen?.takeIf { it.reads }
}

/** «Nu y Rappi», «Nu e Itaú» */
fun List<BankApp>.names(): String {
    val names = filter { it.reads }.map { it.label }
    if (names.size < 2) return names.firstOrNull() ?: "tus bancos"
    if (names.size > 3) return "tus ${names.size} bancos"
    val and = if (Regex("h?i(?!e)", RegexOption.IGNORE_CASE).matchesAt(names.last(), 0)) "e" else "y"
    return "${names.dropLast(1).joinToString(", ")} $and ${names.last()}"
}

/** Before the apps could be chosen, a notification only kept the name of one of the two there were. */
internal object KeptBankApp : JsonTransformingSerializer<BankApp>(BankApp.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        if (element !is JsonPrimitive) return element
        val name = element.content
        return Json.encodeToJsonElement(BankApp.serializer(), BankApp.Known.find { it.label == name } ?: BankApp(name, name))
    }
}
