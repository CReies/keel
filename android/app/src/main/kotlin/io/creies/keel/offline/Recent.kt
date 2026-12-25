package io.creies.keel.offline

import io.creies.keel.api.EntryRole
import io.creies.keel.api.Filter
import io.creies.keel.api.Transaction
import io.creies.keel.categories.domain.Category
import java.text.Normalizer

/** How many transactions are kept to see them without a connection. */
const val RECENT = 400

private val ACCENTS = Regex("[\u0300-\u0302\u0308]")
private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

/** The filters of the list, over what is kept here. */
fun filterRecent(list: List<Transaction>, f: Filter, categories: List<Category>): List<Transaction> {
    if (f.isEmpty) return list
    val text = plain(f.text.trim())
    val chosen = categories.filter { it.id == f.category || (!f.direct && it.parentId == f.category) }.mapTo(HashSet()) { it.id }
    f.category?.let(chosen::add)
    return list.filter { m ->
        (text.isEmpty() || text in plain("${m.description} ${m.note}")) &&
            (f.kind == null || m.kind == f.kind) &&
            (f.from == null || m.date >= f.from) &&
            (f.to == null || m.date <= f.to) &&
            (f.tag == null || f.tag in m.tags) &&
            (f.account == null || m.entries.any { it.accountId == f.account }) &&
            when (f.category) {
                null -> true
                Filter.NO_CATEGORY -> m.kind.hasCategory && m.entries.any { it.role == EntryRole.Main && it.categoryId == null }
                else -> m.entries.any { it.categoryId in chosen }
            }
    }
}
