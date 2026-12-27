package io.creies.keel.e2e

import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** The settings, what is imported and the widget. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SettingsTest : Phone() {
    /** The mode, below the themes. */
    private fun choose(mode: String) {
        downTo(By.text(mode)).click()
        device.wait(Until.findObject(By.text(mode).checked(true)), 2_000)
        Thread.sleep(800)
    }

    @Test
    fun a_settings() {
        open()
        text("Wallet")
        fun shots(look: String) {
            tab("Cuentas")
            tap(By.text("Ajustes"))
            tag("settings-System")
            shot("80-ajustes-$look")
            for (part in listOf("Account", "Look", "Money", "Banker", "Alerts", "Data", "System")) {
                settings(part)
                if (part == "Account") tag("session")
                shot("81-$part-$look")
            }
        }
        shots("claro")
        settings("Look")
        choose("Oscuro")
        shots("oscuro")
        tab("Cuentas")
        text("Wallet")
        shot("12-cuentas-oscuro")
        tap(By.desc("Ocultar montos"))
        text("•••••")
        tap(By.desc("Mostrar montos"))
        settings("Look")
        choose("Automático")
        back()
        containing("modo automático")
        // The next test stops the app by force: what was chosen has to be written.
        Thread.sleep(1_000)
    }

    @Test
    fun a_theNameSetsSailUnlessAskedForLessMotion() {
        fun insist() = tag("brand").run { repeat(5) { click() } }
        open()
        text("Wallet")
        // The emulator runs without animations.
        insist()
        text("¡Buen viento y buena mar!")
        shell("settings put global animator_duration_scale 1")
        try {
            Thread.sleep(5_000)
            insist()
            tag("voyage")
            shot("14-barco")
            gone(By.res("voyage"))
        } finally {
            shell("settings put global animator_duration_scale 0")
        }
    }

    @Test
    fun b_startingOverCanBeCancelledAtEitherStep() {
        open()
        text("Wallet")
        settingsDownTo("Data", "start-over").click()
        text("Cancelar").click()
        gone(By.text("Continuar"))
        tag("start-over").click()
        text("Continuar").click()
        text("¿Seguro?")
        text("Cancelar").click()
        gone(By.text("Sí, eliminar todo"))
        tab("Cuentas")
        text("Wallet")
    }

    @Test
    fun b_categoriesAndBackups() {
        open()
        text("Wallet")
        settingsDownTo("Money", "categories")
        shot("60-ajustes-datos")
        tag("categories").click()
        tag("add-category").click()
        tag("name").text = "Aquarium"
        shot("61-categoria-nueva")
        tag("save").click()
        gone(By.res("save"))
        down("category-list", By.text("Aquarium"))
        shot("62-categorias")
        settingsDownTo("Data", "backups").click()
        tag("copy-now").click()
        text("Copia guardada")
        find(By.text("Descargar"))
        shot("63-copias")
        settingsDownTo("Banker", "banker-settings").click()
        tag("provider")
        shot("64-banker-ajustes")
        back()
        downTo(By.res("discord")).click()
        find(By.desc("Volver"))
        shot("65-discord")
    }

    /** In the screen of Android that chooses files. */
    private fun chooseFile(name: String) {
        val file = By.text(name)
        if (device.wait(Until.findObject(file), 8_000) == null) {
            find(By.desc("Show roots")).click()
            // The drawer and the list have to stop moving.
            Thread.sleep(1_500)
            find(By.text("Downloads")).click()
        }
        find(file)
        Thread.sleep(1_500)
        find(file).click()
    }

    @Test
    fun c_aStatementWithAPasswordIsReadInThePhone() {
        open()
        text("Wallet")
        settingsDownTo("Data", "import").click()
        tag("choose-files")
        shot("66-importar")
        tag("choose-files").click()
        chooseFile("statement.pdf")
        find(By.res("pdf-password"), 60_000).text = "000"
        tag("open-pdf").click()
        text("No abre con esa contraseña.")
        shot("67-contrasena")
        tag("pdf-password").text = "123456"
        tag("open-pdf").click()
        tag("create-Nequi").click()
        text("Importar 3 movimientos")
        shot("68-revisar")
        tag("import-now").click()
        text("Entraron 3 movimientos")
        containing("coincide con el banco")
        shot("69-importado")
        tag("finish-import").click()
        tag("undo-import").click()
        tag("undo-import-yes").click()
        containing("Deshecha.")
        shot("70-deshecha")
    }

    @Test
    fun d_theWidgetOpensWhatEachButtonSays() {
        open()
        text("Wallet")
        settingsDownTo("Look", "widget").click()
        tag("style-Keel")
        shot("73-estilos")
        tag("place-widget").click()
        // The words of the launcher.
        find(By.text(Pattern.compile("(?i)add to home screen|add automatically|add")).clickable(true)).click()
        Thread.sleep(2_000)
        fun onHome(name: String): UiObject2 {
            device.pressHome()
            Thread.sleep(1_000)
            // It may have been left on the next page.
            if (device.wait(Until.findObject(By.text(name)), 5_000) == null) device.swipe(device.displayWidth * 9 / 10, device.displayHeight / 2, device.displayWidth / 10, device.displayHeight / 2, 20)
            return text(name)
        }
        onHome("Transferir")
        shot("71-widget")
        // With the app closed. Stopping it by force would take the widget away, and while it listens to the notifications Android keeps it alive.
        shell("cmd notification disallow_listener $APP/io.creies.keel.bank.Listener")
        Thread.sleep(2_000)
        shell("am kill $APP")
        assertEquals("", shell("pidof $APP"))
        onHome("Ingreso").click()
        typePin()
        find(By.res("amount").focused(true))
        type("1234")
        shot("72-desde-el-widget")
        tag("save").click()
        text("Ingreso guardado")
        onHome("Banker").click()
        tag("message")
        settingsDownTo("Look", "widget").click()
        for (style in listOf("Phone", "Black", "Circles")) {
            downTo(By.res("style-$style")).click()
            Thread.sleep(1_000)
            device.pressHome()
            find(if (style == "Circles") By.desc("Transferir") else By.text("Transferir"))
            shot("74-widget-$style")
            // Not away for long enough to be asked for the PIN.
            if (style != "Circles") shell("am start -W -n $ACTIVITY")
        }
        val sides = listOf("Gasto", "Ingreso", "Transferir", "Banker").map { find(By.desc(it)).visibleBounds }
        assertEquals("All the same", 1, sides.map { it.width() to it.height() }.distinct().size)
        shell("cmd uimode night yes")
        Thread.sleep(2_000)
        shot("75-widget-oscuro")
        shell("cmd uimode night no")
        Thread.sleep(2_000)
        // Without words, each one still says what it is.
        find(By.desc("Gasto")).click()
        find(By.res("amount").focused(true))
    }
}
