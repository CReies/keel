package io.creies.keel.e2e

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

internal const val APP = "io.creies.keel.prueba"
internal const val ACTIVITY = "$APP/io.creies.keel.MainActivity"
internal const val SHOTS = "/sdcard/Pictures/keel"
/** Of the phone, and of the app. */
internal const val PHONE_PIN = "1234"
internal const val MY_LOOK = "Mi mar"
private const val PIN = "2580"
internal const val PATIENCE = 15_000L

/**
 * The phone, with the app as it is delivered, against a real Keel with made-up data (`android/e2e/server.ts`).
 * Each class runs in its own emulator (`run.sh`), its tests one after another; any of them also runs alone, from scratch.
 */
@RunWith(AndroidJUnit4::class)
abstract class Phone {
    protected val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    protected fun shell(command: String): String = device.executeShellCommand(command).trim()

    protected fun shot(name: String) {
        device.waitForIdle(2_000)
        // The splash screen and the movements fade away.
        Thread.sleep(700)
        shell("mkdir -p $SHOTS")
        shell("screencap -p $SHOTS/$name.png")
    }

    @get:Rule
    val watcher = object : TestWatcher() {
        private var began = 0L

        override fun starting(d: Description) {
            began = System.currentTimeMillis()
        }

        override fun failed(e: Throwable, d: Description) {
            shot("failed-${d.methodName}")
            Log.e("KeelE2E", d.methodName, e)
        }

        override fun finished(d: Description) {
            shell("cmd connectivity airplane-mode disable")
            Log.i("KeelE2E", "${d.methodName} took ${(System.currentTimeMillis() - began) / 1_000} s")
        }
    }

    protected fun find(what: BySelector, patience: Long = PATIENCE): UiObject2 =
        device.wait(Until.findObject(what), patience) ?: throw AssertionError("Not on the screen: $what")

    protected fun tag(name: String) = find(By.res(name))

    protected fun text(t: String, patience: Long = PATIENCE) = find(By.text(t), patience)

    protected fun containing(t: String, patience: Long = PATIENCE) = find(By.textContains(t), patience)

    /** Between finding it and touching it, the screen may be drawn again: with another theme everything is. */
    protected fun tap(what: BySelector) {
        for (i in 1..4) {
            try {
                return find(what).click()
            } catch (_: StaleObjectException) {
                Thread.sleep(400)
            }
        }
        find(what).click()
    }

    protected fun gone(what: BySelector) = assertTrue("Still on the screen: $what", device.wait(Until.gone(what), PATIENCE))

    protected fun type(t: String) {
        shell("input text ${t.replace(" ", "%s")}")
    }

    protected fun start(vararg extra: String) {
        shell("am force-stop $APP")
        // A test that failed may have left the notifications open.
        shell("cmd statusbar collapse")
        shell("am start -W ${extra.joinToString(" ")} -n $ACTIVITY")
    }

    protected fun typePin(pin: String = PIN) = pin.forEach { tag("digit-$it").click() }

    /** The app, ready to use. The first time, it logs in: no test needs another one before. */
    protected fun open(vararg extra: String) {
        start(*extra)
        find(By.res(Pattern.compile("address|digit-1")))
        if (device.hasObject(By.res("address"))) logIn()
        if (device.hasObject(By.text("Crea un PIN"))) choosePin() else typePin()
    }

    /** As if it had just been installed. */
    protected fun forget() {
        assertEquals("Success", shell("pm clear $APP"))
        // Its language is also forgotten, and the phone is in English.
        shell("cmd locale set-app-locales $APP --user 0 --locales es-CO")
    }

    protected fun logIn() {
        tag("address").text = "http://10.0.2.2:8787"
        tag("user").text = "admin"
        tag("password").text = "a made-up password"
        tag("enter").click()
        text("Crea un PIN")
    }

    protected fun choosePin() {
        text("Crea un PIN")
        typePin()
        text("Repite el PIN")
        typePin()
    }

    protected fun tab(name: String) = tap(By.text(name))

    /** Once the last screen has finished leaving: its button is also there until then. */
    protected fun back() {
        Thread.sleep(600)
        tap(By.desc(Pattern.compile("Volver|Cerrar")))
    }

    protected fun settings(part: String) {
        tab("Cuentas")
        tap(By.text("Ajustes"))
        downTo(By.res("settings-$part")).click()
        gone(By.res("settings-$part"))
    }

    protected fun settingsDownTo(part: String, name: String): UiObject2 {
        settings(part)
        // It arrives after the page opens, and moves what is under it.
        if (part == "Account") tag("session")
        return downTo(By.res(name))
    }

    /** In the theme of glass the bar is over the end of the list: a gesture that starts there does not move it. */
    protected fun UiObject2.inside() = apply { setGestureMarginPercentage(0.2f) }

    /** Down to something in the screen there is, once the one before has finished leaving: it may also scroll. */
    protected fun downTo(what: BySelector): UiObject2 {
        for (i in 1..3) {
            Thread.sleep(600)
            // A short form does not scroll.
            device.findObject(what)?.takeIf { it.visibleBounds.bottom < device.displayHeight - 350 }?.let { return it }
            // The list may change while it moves, when what Keel answers arrives.
            try {
                // If everything fits, there is nothing to go down through.
                val screen = device.wait(Until.findObject(By.scrollable(true)), 3_000)?.inside() ?: return find(what)
                val found = screen.scrollUntil(Direction.DOWN, Until.findObject(what)) ?: continue
                // Half hidden at the bottom, the tap would land on the bar.
                if (found.visibleBounds.bottom < minOf(screen.visibleBounds.bottom - 150, device.displayHeight - 350)) return found
                screen.scroll(Direction.DOWN, 0.3f)
                Thread.sleep(300)
                device.findObject(what)?.let { return it }
            } catch (_: StaleObjectException) {
            }
        }
        throw AssertionError("Not on the screen: $what")
    }

    /** Little by little: a long part may go by between two looks. */
    protected fun down(list: String, what: BySelector): UiObject2 {
        repeat(40) {
            device.findObject(what)?.let { return it }
            try {
                tag(list).scroll(Direction.DOWN, 0.35f)
            } catch (_: StaleObjectException) {
            }
        }
        throw AssertionError("Not in $list: $what")
    }

    protected fun toTheTop() {
        // The screen before may still be leaving, and a single gesture may stop halfway.
        Thread.sleep(600)
        repeat(3) {
            try {
                device.findObject(By.scrollable(true))?.scroll(Direction.UP, 5f)
            } catch (_: StaleObjectException) {
                Thread.sleep(300)
            }
        }
        Thread.sleep(600)
    }

    /** In the screen of Android that chooses files. Among the recent ones, the captures of the tests push it down. */
    protected fun chooseFile(name: String) {
        val file = By.text(name)
        find(By.desc("Show roots"))
        for (i in 1..3) {
            // It may open where the last file was chosen. Its place in the list has to stop moving.
            if (device.wait(Until.hasObject(file), 4_000)) Thread.sleep(1_500)
            if (device.hasObject(file)) break
            Log.i("KeelE2E", "Without $name, try $i: ${device.findObjects(By.textContains("")).mapNotNull { it.text }}")
            find(By.desc("Show roots")).click()
            Thread.sleep(1_500)
            find(By.text("Downloads"))
            // The title of the page behind the drawer may say the same, higher up.
            device.findObjects(By.text("Downloads")).maxBy { it.visibleBounds.top }.click()
        }
        // Those copied before the others are at the bottom.
        if (!device.hasObject(file)) device.findObject(By.scrollable(true).hasDescendant(By.textEndsWith(".keel")))?.scrollUntil(Direction.DOWN, Until.findObject(file))
        find(file).click()
    }

    /** The emulator is slower than a phone: it only warns of a big step back. */
    protected fun startsFast(name: String) {
        val times = List(7) {
            shell("am force-stop $APP")
            Thread.sleep(1_000)
            Regex("""TotalTime: (\d+)""").find(shell("am start -W -n $ACTIVITY"))!!.groupValues[1].toInt()
        }.sorted()
        Log.i("KeelE2E", "$name: median ${times[3]} ms of $times")
        assertTrue("$name of $times", times[3] < 3_000)
    }
}
