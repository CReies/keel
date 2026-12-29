package io.creies.keel.importing.domain

/** What is left to review, in order. */
sealed interface ImportPart {
    val id: String

    class Actual(override val id: String, val file: NamedFile, val statements: List<ProductStatements>) : ImportPart
    class Statements(override val id: String, val name: String, val products: List<ProductStatements>) : ImportPart
    class Platform(override val id: String, val platform: PlatformStatements) : ImportPart
    class Csv(override val id: String, val name: String, val text: String) : ImportPart
    class Categories(override val id: String, val text: String) : ImportPart
}

/** The files, with the text of the PDFs that could be opened. */
class Loaded(val files: Sorted, val texts: List<StatementText>, val locked: List<NamedFile>, val broken: List<String>)

sealed interface Step {
    class Start(val error: String? = null) : Step
    class Reading(val done: Int, val total: Int) : Step
    class Password(val loaded: Loaded, val failed: Boolean) : Step
    class Review(val parts: List<ImportPart>, val unrecognized: List<String>) : Step
}
