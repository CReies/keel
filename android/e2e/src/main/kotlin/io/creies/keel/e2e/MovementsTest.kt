package io.creies.keel.e2e

import android.util.Log
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** What is spent and received, also without a network, and what the panel draws with it. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MovementsTest : Phone() {
    @Test
    fun a_recordsAnExpense() {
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
    fun b_movementsAreFoundAndEdited() {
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
    fun c_thePanelDrawsAndOpensWhatItShows() {
        // As on a phone, with everything moving.
        shell("settings put global animator_duration_scale 1")
        open()
        text("Wallet")
        tag("month")
        shell("mkdir -p $SHOTS")
        val video = thread { shell("screenrecord --time-limit 45 --size 540x960 $SHOTS/panel.mp4") }
        tab("Panel")
        val pace = tag("pace").text
        shot("13-panel")
        find(By.desc("Día del gasto acumulado")).let { device.click(it.visibleBounds.left + it.visibleBounds.width() / 3, it.visibleBounds.centerY()) }
        assertTrue("Touching the chart did not choose a day", device.wait(Until.gone(By.text(pace)), PATIENCE))
        val panel = tag("panel")
        panel.scrollUntil(Direction.DOWN, Until.findObject(By.text("Hogar y servicios")))
        shot("14-torta")
        text("Barras").click()
        shot("15-barras")
        text("Hogar y servicios").click()
        text("Ver sus movimientos")
        text("Servicios")
        shot("16-categoria")
        text("Ver sus movimientos").click()
        text("Electricity")
        back()
        text("Ver sus movimientos")
        back()
        tag("panel").scrollUntil(Direction.DOWN, Until.findObject(By.text("Te quedó")))
        shot("17-mes-a-mes")
        tab("Cuentas")
        text("Wallet")
        video.join()
        shell("settings put global animator_duration_scale 0")
    }

    @Test
    fun d_offlineItWaitsAndArrivesOnce() {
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
    fun e_sendsWithTheAppClosed() {
        // While it listens to the notifications, Android keeps it alive.
        shell("cmd notification disallow_listener $APP/io.creies.keel.bank.Listener")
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

    /** A finger that goes down, held where it ends while it is looked at. */
    private fun pull(from: Int, to: Int, name: String) {
        val x = device.displayWidth / 2
        shell("input motionevent DOWN $x $from")
        for (y in from + 50..to step 50) shell("input motionevent MOVE $x $y")
        shell("screencap -p $SHOTS/$name.png")
        shell("input motionevent UP $x $to")
        Thread.sleep(800)
    }

    /** The newest is never above what is seen, waiting for someone to go up for it. */
    @Test
    fun f_theListStartsWithTheNewest() {
        shell("settings put global animator_duration_scale 1")
        open()
        text("Wallet")
        tab("Movimientos")
        text("Electricity")
        shot("18-arriba")
        pull(900, 1_500, "19-arriba-estirada")
        // The only one of its day: with it goes its date, and it comes back above the first one there is.
        text("Electricity").click()
        text("Eliminar").click()
        text("Deshacer")
        gone(By.text("Electricity"))
        shot("20-sin-el-primero")
        text("Deshacer").click()
        Thread.sleep(2_500)
        shot("21-de-vuelta")
        val isSeen = device.hasObject(By.text("Electricity"))
        pull(900, 1_500, "22-de-vuelta-estirada")
        shell("settings put global animator_duration_scale 0")
        assertTrue("What came back is out of sight, above the list", isSeen)
    }
}
