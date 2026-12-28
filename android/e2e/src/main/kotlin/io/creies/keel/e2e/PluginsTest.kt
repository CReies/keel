package io.creies.keel.e2e

import androidx.test.uiautomator.By
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** What teaches Keel to read each bank, with an official list and banks that are made up. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PluginsTest : Phone() {
    @Test
    fun a_oneOfTheListIsInstalledAndTakenAway() {
        open()
        text("Wallet")
        settings("Plugins")
        tag("plugin-demo")
        downTo(By.res("install-west"))
        shot("90-plugins")
        tag("install-west").click()
        containing("Revisado.")
        text("No puede enviarlos: no tiene internet.")
        shot("91-instalar")
        tag("plugin-yes").click()
        text("West Bank instalado")
        tag("plugin-west").click()
        tag("remove-plugin").click()
        containing("Lo que ya importaste se queda.")
        shot("92-quitar")
        tag("plugin-yes").click()
        text("West Bank se quitó")
        downTo(By.res("install-west"))
    }

    @Test
    fun b_oneFromAFileSaysThatNobodyReviewedIt() {
        open()
        text("Wallet")
        settingsDownTo("Plugins", "plugin-file").click()
        chooseFile("demo-2.keel")
        text("Nadie lo ha revisado.", 30_000)
        containing("Reemplaza la versión")
        shot("93-desde-archivo")
        tag("plugin-yes").click()
        text("Demo instalado")
        containing("Versión 2.0.0")
    }

    @Test
    fun c_importingAsksForThePluginOfTheBank() {
        open()
        text("Wallet")
        settings("Plugins")
        tag("plugin-demo").click()
        tag("remove-plugin").click()
        tag("plugin-yes").click()
        text("Aún no hay ninguno. Instala los de tus bancos.")
        settingsDownTo("Data", "import").click()
        tag("bank-notice")
        text("Instala el plugin de tu banco")
        shot("94-aviso")
        tag("see-plugins").click()
        downTo(By.res("install-demo")).click()
        tag("plugin-yes").click()
        text("Demo instalado")
        back()
        tag("choose-files")
        gone(By.res("bank-notice"))
    }
}
