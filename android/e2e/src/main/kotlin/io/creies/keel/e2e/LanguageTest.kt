package io.creies.keel.e2e

import androidx.test.uiautomator.By
import org.junit.Test

/** Alone in its group: it leaves the person of the tests reading another language. */
class LanguageTest : Phone() {
    @Test
    fun choosingALanguageWritesKeelAgainAndIsKept() {
        open()
        text("Wallet")
        settingsDownTo("Account", "language").click()
        tap(By.text("Deutsch"))
        // Keel starts again by itself, and it is locked as whenever it opens.
        tag("digit-1")
        typePin()
        tab("Konten")
        text("Wallet")
        shot("95-konten")
        tap(By.text("Einstellungen"))
        // What is read as soon as the app starts is also in German.
        containing("utomatisch")
        shot("96-einstellungen")
        open()
        text("Buchungen")
        shot("97-uebersicht")
        // The names of a list, that are read once.
        tag("record").click()
        text("Ausgabe")
        shot("98-erfassen")
    }
}
