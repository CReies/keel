package io.creies.keel.core.language

import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.dayAndMonth
import io.creies.keel.core.format.dayName
import io.creies.keel.core.format.inside
import io.creies.keel.core.format.listed
import io.creies.keel.core.format.monthOnly
import io.creies.keel.core.format.ofUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class TextsTest {
    @After
    fun backToSpanish() = speak(Language.Es, Catalog())

    @Test
    fun aTextWithoutATranslationStaysInSpanishWithItsValuesInPlace() {
        speak(Language.En, Catalog(mapOf("Quedan {count} de {amount}" to "{amount}, {count} left")))
        assertEquals("$ 5, 3 left", tr("Quedan {count} de {amount}", "count" to 3, "amount" to "$ 5"))
        assertEquals("Hola, Ana", tr("Hola, {name}", "name" to "Ana"))
        // A value is not looked into: it may have been written by a person.
        assertEquals("{b}x", tr("{a}{b}", "a" to "{b}", "b" to "x"))
    }

    @Test
    fun theFirstLanguageKeelSpeaksOrEnglish() {
        assertEquals(listOf(Language.Fr, Language.De, Language.En, Language.En), listOf(listOf("fr", "en"), listOf("pt", "de"), listOf("pt"), emptyList()).map(::languageFor))
    }

    @Test
    fun datesFollowThePatternOfEachLanguage() {
        assertEquals("5 de marzo", dayAndMonth("2026-03-05"))
        speak(Language.De, Catalog(mapOf("d 'de' MMMM" to "d. MMMM", "EEEE, d 'de' MMMM" to "EEEE, d. MMMM")))
        assertEquals("5. März", dayAndMonth("2026-03-05"))
        assertEquals("Donnerstag, 5. März", dayName("2026-03-05", today = "2026-04-01"))
        speak(Language.Ru, Catalog(mapOf("d 'de' MMMM" to "d MMMM")))
        assertEquals("5 марта", dayAndMonth("2026-03-05"))
        assertEquals("март", monthOnly("2026-03-05"))
    }

    @Test
    fun whatDependsOnTheSpanishGrammarIsLeftToSpanish() {
        assertEquals("Nequi e Itaú", listOf("Nequi", "Itaú").listed())
        assertEquals("gasto", "Gasto".inside())
        speak(Language.De, Catalog(mapOf("{names} y {last}" to "{names} und {last}")))
        assertEquals("Nequi, Nu und Itaú", listOf("Nequi", "Nu", "Itaú").listed())
        assertEquals("Ausgabe", "Ausgabe".inside())
        assertEquals("USD", Currency.USD.ofUnit)
    }
}
