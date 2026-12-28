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

    @Test
    fun d_oneOfInvestmentsSaysWhatItAsksAndKeepsItsKey() {
        open()
        text("Wallet")
        settingsDownTo("Plugins", "plugin-file").click()
        chooseFile("broker.keel")
        containing("Keel pedirá precios a prices.example.com.", 30_000)
        shot("95-pide-precios")
        tag("plugin-yes").click()
        containing("Ábrelo para escribir su clave")
        toTheTop()
        tag("plugin-demo-broker").click()
        tag("plugin-key").text = "made-up-token"
        shot("96-clave")
        tag("save-plugin-key").click()
        text("API token: guardada y cifrada.")
        tag("close-plugin").click()
    }

    @Test
    fun e_theStatementOfAPlatformIsReviewedAndItsPriceArrives() {
        open()
        text("Wallet")
        settingsDownTo("Data", "import").click()
        tag("choose-files").click()
        chooseFile("broker.pdf")
        find(By.res("platform-account"), 60_000)
        text("Importar 3 movimientos")
        containing("la plataforma dice 36 unidades y Keel, 35 unidades.")
        shot("97-plataforma")
        tag("import-now").click()
        text("Entraron 3 movimientos")
        shot("98-plataforma-importada")
        text("Demo Broker").click()
        text("Demo Corp").click()
        tag("edit-asset").click()
        tag("quote-source").click()
        text("Lo trae Demo Broker").click()
        tag("quote-code").text = "DEMO"
        downTo(By.res("try-quote")).click()
        containing("Cada unidad vale")
        shot("99-precio-de-un-plugin")
        tag("save").click()
        containing("publicado el")
        settingsDownTo("Data", "import").click()
        containing("Creó 1 movimiento y 2 operaciones.")
        tag("undo-import").click()
        tag("undo-import-yes").click()
        containing("Deshecha.")
    }
}
