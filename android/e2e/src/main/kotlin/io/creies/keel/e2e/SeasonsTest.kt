package io.creies.keel.e2e

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.regex.Pattern
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** The theme that changes with the date, and the adornments over the others. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SeasonsTest : Looks() {
    private val days = listOf(
        "2027-01-15" to "Invierno", "2027-04-15" to "Primavera", "2027-07-15" to "Verano", "2026-10-10" to "Otoño",
        "2026-09-19" to "Amor y Amistad", "2026-10-31" to "Halloween", "2026-12-07" to "Velitas", "2026-12-24" to "Navidad", "2026-12-31" to "Año Nuevo",
    )

    /** The other tests run without animations: they are faster. */
    private fun animations(on: Boolean) {
        shell("settings put global animator_duration_scale ${if (on) 1 else 0}")
        Thread.sleep(500)
    }

    private fun setDay(date: String) {
        val at = LocalDateTime.parse("${date}T15:00:00").atZone(ZoneId.of("America/Bogota")).toInstant()
        shell("settings put global auto_time 0")
        shell("cmd alarm set-time ${at.toEpochMilli()}")
        if (shell("date -u +%F") != date) shell("su 0 date -u @${at.epochSecond}")
        assertEquals("The clock of the phone", date, shell("date -u +%F"))
    }

    @After
    fun asItWas() {
        animations(false)
        shell("settings put global low_power 0")
        shell("cmd battery reset")
        shell("settings put global auto_time 1")
        shell("cmd uimode night no")
    }

    @Test
    fun a_seasons() = looksGood("seasons")

    private fun use(look: String) {
        settings("Look")
        // It is still where it was left.
        toTheTop()
        downTo(By.res(look)).click()
        tag("save").click()
        text("En uso")
    }

    @Test
    fun b_eachThingThereIsToSee() {
        open()
        text("Wallet")
        use("look-seasons")
        animations(true)
        for ((date, name) in days) {
            setDay(date)
            for (mode in listOf("claro", "oscuro")) {
                shell("cmd uimode night ${if (mode == "claro") "no" else "yes"}")
                open()
                text("Wallet")
                shot("b-$date-$mode-1-cuentas")
                if (name in listOf("Verano", "Otoño", "Halloween", "Velitas", "Año Nuevo")) {
                    downTo(By.res("add-account"))
                    tag("account-list").inside().scroll(Direction.DOWN, 1f)
                    shot("b-$date-$mode-2-final")
                }
            }
            settings("Look")
            downTo(By.res("adornments"))
            containing("Ahora, $name.")
        }
        shell("cmd uimode night no")
        open()
        use("look-keel")
    }

    /** Without the bar of the phone, which has a clock. */
    private fun picture(): Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().let { Bitmap.createBitmap(it, 0, 160, it.width, it.height - 300) }

    private fun moves(): Boolean {
        Thread.sleep(1_500)
        val before = picture()
        Thread.sleep(700)
        return !picture().sameAs(before)
    }

    /** What was changed may take a moment to arrive, and the battery saver also puts the phone in dark. */
    private fun stops() = (1..6).any { !moves() }

    @Test
    fun c_overAnyThemeAndStill() {
        setDay("2026-12-24")
        animations(true)
        open()
        text("Wallet")
        assertTrue("Nothing moves without adornments", stops())
        settings("Look")
        downTo(By.res("adornments")).click()
        assertTrue("The adornments move", moves())
        shot("c1-ajustes")
        // The battery saver only stops them if it is left as it comes.
        shell("cmd battery unplug")
        shell("settings put global low_power 1")
        assertTrue("They stop with the battery saver", stops())
        downTo(By.res("effects-saver")).click()
        assertTrue("They go on with the battery saver", moves())
        downTo(By.res("effects-saver")).click()
        shell("settings put global low_power 0")
        assertTrue("They come back after the battery saver", moves())
        animations(false)
        assertTrue("They stop when the phone removes the animations", stops())
        animations(true)
        downTo(By.res("effects")).click()
        assertTrue("They stop when they are turned off", stops())
        downTo(By.res("effects")).click()
        for (theme in listOf("pastel", "dots", "neon", "glass")) {
            tab("Cuentas")
            use("look-$theme")
            tab("Cuentas")
            toTheTop()
            shot("c2-$theme-claro")
        }
        use("look-keel")
        toTheTop()
        downTo(By.res("adornments")).click()
        assertTrue("Nothing is left", stops())
    }

    /** Beside the date of the day on top, where there is nothing written. */
    private fun besideTheDate(): Bitmap {
        val day = Pattern.compile("Hoy|Ayer|.* de (enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|octubre|noviembre|diciembre).*")
        val at = device.wait(Until.findObjects(By.text(day)), PATIENCE).map { it.visibleBounds }.filter { it.height() > 30 }.minBy { it.top }
        val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        return Bitmap.createBitmap(screen, at.centerX(), at.top, at.width() / 2, at.height())
    }

    private fun Bitmap.isPlain(): Boolean {
        val all = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        return all.all { it == all[0] }
    }

    @Test
    fun d_theSnowGoesBehindTheDates() {
        setDay("2026-12-24")
        animations(true)
        open()
        text("Wallet")
        use("look-seasons")
        tab("Movimientos")
        text("Taxi")
        shot("d1-movimientos")
        val before = besideTheDate()
        assertTrue("The date covers the snow", (1..12).any { Thread.sleep(700); !besideTheDate().sameAs(before) })
        // Still, whatever is there can only be what goes by under the date.
        animations(false)
        assertTrue("They stop", stops())
        repeat(8) {
            find(By.scrollable(true)).scroll(Direction.DOWN, 0.06f)
            Thread.sleep(500)
            if (it == 3) shot("d2-fecha-fija")
            assertTrue("The movements are read under the date, after $it", besideTheDate().isPlain())
        }
        toTheTop()
        tab("Cuentas")
        use("look-keel")
    }
}
