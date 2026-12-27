package io.creies.keel.bank.domain

import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the user explained about a place. */
@Serializable
data class Concept(
    /** As [placeKey] writes it. */
    val place: String,
    val kind: TransactionKind,
    val description: String,
    @SerialName("category_id") val category: String? = null,
    /** The next ones are recorded without asking. */
    val automatic: Boolean = true,
) {
    val key get() = ConceptKey(place, kind)
}

@Serializable
data class ConceptKey(val place: String, val kind: TransactionKind)

/** The account of each product of a bank. */
@Serializable
data class Product(val name: String, @SerialName("account_id") val account: String)

/** The bank does not always write it the same. */
fun placeKey(place: String) = place.trim().uppercase()

/** What Keel remembers, to ask only once. It lives in the server: another phone also knows it. */
@Serializable
data class Memory(val concepts: List<Concept> = emptyList(), val products: List<Product> = emptyList()) {
    fun of(m: Movement): Concept? = placeKey(m.place).takeIf { it.isNotEmpty() }?.let { place -> concepts.find { it.key == ConceptKey(place, m.kind) } }
    fun account(source: String): String? = products.find { it.name == source }?.account
}

/** What was learned here and Keel does not know yet. */
@Serializable
data class MemoryChange(val concepts: List<Concept> = emptyList(), val forgotten: List<ConceptKey> = emptyList(), val products: List<Product> = emptyList()) {
    val isEmpty get() = concepts.isEmpty() && forgotten.isEmpty() && products.isEmpty()

    /** The last word about each thing wins. */
    fun then(next: MemoryChange): MemoryChange {
        val told = next.concepts.map { it.key } + next.forgotten
        return MemoryChange(
            concepts.filter { it.key !in told } + next.concepts,
            forgotten.filter { it !in told } + next.forgotten,
            products.filter { p -> next.products.none { it.name == p.name } } + next.products,
        )
    }

    /** What is left once `sent` arrived: what changed in the meantime. */
    fun without(sent: MemoryChange) = MemoryChange(concepts - sent.concepts.toSet(), forgotten - sent.forgotten.toSet(), products - sent.products.toSet())

    fun on(m: Memory) = Memory(
        m.concepts.filter { k -> k.key !in forgotten && concepts.none { it.key == k.key } } + concepts,
        m.products.filter { p -> products.none { it.name == p.name } } + products,
    )
}
