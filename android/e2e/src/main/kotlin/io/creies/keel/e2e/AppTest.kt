package io.creies.keel.e2e

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

private const val APP = "io.creies.keel.prueba"
private const val ACTIVITY = "$APP/io.creies.keel.MainActivity"
private const val SHOTS = "/sdcard/Pictures/keel"
private const val PIN = "1234"
private const val PATIENCE = 15_000L

/** The app as it is delivered, against a real Keel with made-up data (`android/e2e/server.ts`). One after another: the first one logs in. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AppTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun shell(command: String): String = device.executeShellCommand(command).trim()
    private fun shot(name: String) {
        device.waitForIdle(2_000)
        // The splash screen and the movements fade away.
        Thread.sleep(700)
        shell("mkdir -p $SHOTS")
        shell("screencap -p $SHOTS/$name.png")
    }

    @get:Rule
    val onFailure = object : TestWatcher() {
        override fun failed(e: Throwable, d: Description) {
            shot("failed-${d.methodName}")
            Log.e("KeelE2E", d.methodName, e)
        }

        override fun finished(d: Description) {
            shell("cmd connectivity airplane-mode disable")
        }
    }

    private fun find(what: BySelector, patience: Long = PATIENCE): UiObject2 =
        device.wait(Until.findObject(what), patience) ?: throw AssertionError("Not on the screen: $what")
    private fun tag(name: String) = find(By.res(name))
    private fun text(t: String, patience: Long = PATIENCE) = find(By.text(t), patience)
    private fun containing(t: String, patience: Long = PATIENCE) = find(By.textContains(t), patience)
    private fun gone(what: BySelector) = assertTrue("Still on the screen: $what", device.wait(Until.gone(what), PATIENCE))
    private fun type(t: String) {
        shell("input text ${t.replace(" ", "%s")}")
    }

    private fun open(vararg extra: String) {
        shell("am force-stop $APP")
        shell("am start -W ${extra.joinToString(" ")} -n $ACTIVITY")
    }

    private fun tab(name: String) = text(name).click()

    @Test
    fun a1_logsIn() {
        open()
        val address = tag("address")
        shot("01-entrar")
        address.text = "http://10.0.2.2:8787"
        tag("password").text = "not this one"
        tag("enter").click()
        tag("error")
        tag("password").text = "a made-up password"
        tag("enter").click()
        text("Wallet")
        shot("02-cuentas")
        containing("630.000")
    }

    @Test
    fun b1_recordsAnExpense() {
        open()
        text("Wallet")
        val start = System.currentTimeMillis()
        tag("record").click()
        tag("amount")
        // The amount is ready to type, without touching anything.
        find(By.res("amount").focused(true))
        type("30000")
        containing("30.000")
        shot("03-registrar")
        tag("save").click()
        text("Gasto guardado")
        Log.i("KeelE2E", "Recording took ${System.currentTimeMillis() - start} ms")
        containing("600.000")
        text("Deshacer").click()
        containing("630.000")
    }

    @Test
    fun b2_movementsAreFoundAndEdited() {
        open()
        text("Wallet")
        tab("Movimientos")
        text("Taxi")
        shot("04-movimientos")
        tag("search").text = "cafe"
        gone(By.text("Taxi"))
        text("Café").click()
        tag("description").text = "Coffee beans"
        shot("05-editar")
        tag("save").click()
        text("Gasto guardado")
        tag("search").text = "beans"
        text("Coffee beans")
        tag("filters").click()
        tag("filter-kind")
        shot("06-filtros")
    }

    @Test
    fun c1_offlineItWaitsAndArrivesOnce() {
        open()
        text("Wallet")
        shell("cmd connectivity airplane-mode enable")
        tag("record").click()
        find(By.res("amount").focused(true))
        type("10000")
        // The rest of the form is under the keyboard.
        device.pressBack()
        tag("description").text = "Offline lunch"
        tag("save").click()
        containing("1 movimiento por enviar")
        containing("620.000")
        shot("07-sin-conexion")

        // A new version installed on top finds it still there.
        val apk = shell("pm path $APP").lines().first().removePrefix("package:")
        shell("cp $apk /data/local/tmp/keel.apk")
        assertEquals("Success", shell("pm install -r /data/local/tmp/keel.apk"))
        open()
        containing("1 movimiento por enviar")
        containing("620.000")

        shell("cmd connectivity airplane-mode disable")
        assertTrue(device.wait(Until.gone(By.res("offline")), 90_000))
        gone(By.textContains("por enviar"))
        containing("620.000")
        tab("Movimientos")
        tag("search").text = "Offline"
        text("Offline lunch")
        gone(By.text("Taxi"))
        assertEquals(1, device.findObjects(By.text("Offline lunch")).size)
    }

    @Test
    fun d1_theBankerProposesAndTheUserConfirms() {
        open()
        text("Wallet")
        tab("Banker")
        tag("message").text = "Lunch 20000 from Wallet"
        tag("send").click()
        tag("proposal")
        shot("08-banker")
        tag("confirm").click()
        text("Guardado")
        tab("Cuentas")
        containing("600.000")
    }

    @Test
    fun d2_aVoiceNoteBecomesAProposal() {
        open()
        text("Wallet")
        tab("Banker")
        tag("voice").click()
        // While it appears, the question ignores the first taps.
        val allow = By.res(Pattern.compile(".*:id/permission_allow_foreground_only_button"))
        find(allow)
        for (i in 1..5) {
            device.findObject(allow)?.click()
            if (device.wait(Until.gone(allow), 2_000)) break
        }
        tag("recording")
        Thread.sleep(2_000)
        shot("09-voz")
        tag("send-voice").click()
        tag("proposal")
        text("Coffee")
        // Corrected in the form before confirming.
        tag("edit").click()
        tag("amount").text = "7000"
        tag("save").click()
        text("Guardado")
        tab("Cuentas")
        containing("593.000")
    }

    @Test
    fun d3_aPhotoIsTakenAndSent() {
        open()
        text("Wallet")
        tab("Banker")
        tag("camera").click()
        val shutter = By.res(Pattern.compile(".*:id/shutter_button"))
        // The camera introduces itself the first time.
        for (i in 1..6) {
            if (device.wait(Until.findObject(shutter), 5_000) != null) break
            device.findObject(By.text(Pattern.compile("(?i)next|ok|allow|while using the app|siguiente")))?.click()
        }
        find(shutter).click()
        find(By.res(Pattern.compile(".*:id/done_button"))).click()
        find(By.desc("Foto 1"))
        shot("10-foto")
        tag("message").text = "Bread 3000 from Wallet"
        tag("send").click()
        tag("proposal")
        text("Bread")
    }

    @Test
    fun e1_asksForTheCodeOfThePhone() {
        shell("locksettings set-pin $PIN")
        try {
            open()
            assertNull("It opened without asking", device.wait(Until.findObject(By.text("Wallet")), 3_000))
            type(PIN)
            shell("input keyevent 66")
            text("Wallet")
        } finally {
            shell("locksettings clear --old $PIN")
        }
    }

    @Test
    fun e2_theShortcutOpensTheForm() {
        assertTrue(shell("dumpsys shortcut $APP").contains("Registrar un movimiento"))
        open("-a", "io.creies.keel.RECORD")
        find(By.res("amount").focused(true))
    }

    @Test
    fun f1_settings() {
        open()
        text("Wallet")
        text("Ajustes").click()
        text("Oscuro").click()
        shot("11-ajustes")
        device.pressBack()
        text("Wallet")
        shot("12-cuentas-oscuro")
        find(By.desc("Ocultar montos")).click()
        text("•••••")
        find(By.desc("Mostrar montos")).click()
        text("Ajustes").click()
        text("Automático").click()
    }

    @Test
    fun f2_startsFast() {
        val times = List(7) {
            shell("am force-stop $APP")
            Thread.sleep(1_000)
            Regex("""TotalTime: (\d+)""").find(shell("am start -W -n $ACTIVITY"))!!.groupValues[1].toInt()
        }.sorted()
        // The emulator is slower than a phone: it only warns of a big step back.
        Log.i("KeelE2E", "Cold start: median ${times[3]} ms of $times")
        assertTrue("Cold start of $times", times[3] < 3_000)
    }

    @Test
    fun f3_sendsWithTheAppClosed() {
        open()
        text("Wallet")
        shell("cmd connectivity airplane-mode enable")
        tag("record").click()
        find(By.res("amount").focused(true))
        type("1000")
        tag("save").click()
        containing("1 movimiento por enviar")
        device.pressHome()
        Thread.sleep(2_000)
        shell("am kill $APP")
        assertEquals("", shell("pidof $APP"))
        shell("cmd connectivity airplane-mode disable")
        Thread.sleep(75_000)
        // Without a network again, what is no longer waiting can only have left in between.
        shell("cmd connectivity airplane-mode enable")
        Thread.sleep(3_000)
        open()
        tag("offline")
        assertNull("It did not leave with the app closed", device.wait(Until.findObject(By.textContains("por enviar")), 5_000))
    }

    @Test
    fun g1_logsOutAndForgets() {
        open()
        text("Wallet")
        text("Ajustes").click()
        val screen = find(By.scrollable(true))
        screen.scrollUntil(Direction.DOWN, Until.findObject(By.text("Cerrar sesión")))
        text("Cerrar sesión").click()
        tag("address")
        open()
        tag("address")
        assertNull(device.findObject(By.text("Wallet")))
    }
}
