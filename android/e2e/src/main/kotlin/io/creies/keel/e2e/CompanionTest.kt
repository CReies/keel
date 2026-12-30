package io.creies.keel.e2e

import android.graphics.Bitmap
import android.graphics.Point
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** The edge that Keel gives to a companion on a dark page. */
private const val PALE = 0xffefe9da.toInt()

/** The egg that hides in the app and who comes out of it. Whoever plays had already found four. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class CompanionTest : Phone() {
    private val pet = By.res("companion")

    @After
    fun rest() {
        shell("settings put global animator_duration_scale 0")
        shell("cmd uimode night no")
    }

    /** The screens where it may be. It is in one of them, or in the next one if it did not fit there. */
    private val ways = listOf<Pair<String, () -> Unit>>(
        "accounts" to {},
        "panel" to { tab("Panel") },
        "settings" to { tap(By.text("Ajustes")) },
        "cards" to { downTo(By.res("cards-link")).click() },
        "goals" to { downTo(By.res("goals")).click() },
        "budgets" to { downTo(By.res("budgets")).click() },
        "investments" to { downTo(By.res("investments")).click() },
        "loans" to { downTo(By.res("loans")).click() },
        "installments" to { downTo(By.res("installments")).click() },
        "calendar" to { downTo(By.res("calendar")).click() },
    )

    private fun findEgg(): UiObject2 {
        repeat(3) {
            ways.forEach { (name, go) ->
                tab("Cuentas")
                toTheTop()
                go()
                device.wait(Until.findObject(By.res("egg")), 3_500)?.let {
                    shot("90-huevo-$name")
                    return it
                }
            }
        }
        throw AssertionError("The egg is nowhere")
    }

    /** With Nube already there, or looking for it. */
    private fun openWithNube() {
        open()
        text("Wallet")
        if (device.wait(Until.hasObject(By.text("Nube")), 3_000)) return
        findEgg().click()
        tag("dots")
        shot("91-puntos")
        // The settings, where it hides some days, also have something with the name of the tab.
        tab("Cuentas")
        tab("Banker")
        text("¿Quién te acompaña?")
        shot("92-quien-te-acompana")
        tag("pet-calico").click()
        tag("banker-name").text = "Nube"
        tap(By.res("save-company"))
        text("Nube")
        find(pet)
    }

    @Test
    fun a_theFifthEggBringsSomebody() {
        openWithNube()
        assertEquals("It does not hide any more", null, device.findObject(By.res("egg")))
        shot("93-nube-en-el-chat")
        tab("Cuentas")
        find(pet)
        shot("94-nube-en-cuentas")
        shell("cmd uimode night yes")
        Thread.sleep(2_000)
        shot("95-nube-de-noche")
    }

    @Test
    fun b_itIsTakenSomewhereElseToItsDoorAndOutOfIt() {
        openWithNube()
        tab("Cuentas")
        val before = find(pet).visibleCenter
        find(pet).drag(Point(device.displayWidth / 2, device.displayHeight / 3), 1_500)
        Thread.sleep(1_000)
        val after = find(pet).visibleCenter
        assertTrue("From $before to $after", after.y < before.y - 100 || kotlin.math.abs(after.x - before.x) > 50)
        shot("96-movida")
        find(pet).click()
        // Its words are only drawn: they are seen in the picture, with the door.
        Thread.sleep(2_200)
        shot("97-puerta")
        find(pet).drag(find(By.text("Nube")).visibleCenter, 1_500)
        gone(pet)
        containing("está en casa")
        shot("97-en-casa")

        // Out of its icon, without going to the chat.
        find(By.text("Nube")).drag(Point(device.displayWidth / 2, device.displayHeight / 2), 1_500)
        find(pet)
        assertFalse("It went to the chat", device.hasObject(By.res("message")))
        shot("97-afuera")
        settings("Banker")
        downTo(By.res("companion-out")).click()
        gone(pet)
        downTo(By.res("companion-out")).click()
        find(pet)
        shot("98-ajustes")
    }

    @Test
    fun c_itIsAliveAndGoesToTheChat() {
        openWithNube()
        shell("settings put global animator_duration_scale 1")
        open()
        text("Wallet")
        val before = find(pet).visibleCenter
        // It sits and sleeps when it wants to: now and then for a good while.
        val moved = (1..60).any {
            Thread.sleep(1_000)
            if (it % 4 == 0 && it <= 12) shell("screencap -p $SHOTS/99-viva-$it.png")
            device.findObject(pet)?.let { seen -> seen.visibleCenter != before } == true && it >= 12
        }
        assertTrue("It never moved from $before", moved)
        tab("Nube")
        Thread.sleep(5_000)
        val at = find(pet).visibleBounds
        assertTrue("Not in its corner: $at", at.right > device.displayWidth - 20)
        tag("message").text = "Lunch 20000 from Wallet"
        tag("send").click()
        tag("proposal")
        shell("screencap -p $SHOTS/99-viva-propone.png")
        tag("confirm").click()
        text("Guardado")
        shell("screencap -p $SHOTS/99-viva-celebra.png")
    }

    private fun picture(tag: String): Bitmap {
        val at = tag(tag).visibleBounds
        return Bitmap.createBitmap(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(), at.left, at.top, at.width(), at.height())
    }

    private fun Bitmap.has(color: Int): Boolean {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return color in pixels
    }

    /** The picture arrives a moment after its place. */
    private fun soonHas(color: Int) = (1..10).any {
        Thread.sleep(500)
        picture("companion").has(color)
    }

    /** With Plum from its file, or already there. */
    private fun openWithPlum(onPreview: () -> Unit = {}) {
        openWithNube()
        val add = settingsDownTo("Banker", "add-pet")
        if (device.hasObject(By.res("pet-own-plum"))) return
        add.click()
        chooseFile("plum.keel")
        find(By.res("pet-yes"), 30_000)
        onPreview()
        tag("pet-yes").click()
        text("Plum ya te acompaña")
        find(By.res("pet-own-plum"))
    }

    @Test
    fun d_oneOfTheirOwnIsSeenWalkingAndKept() {
        openWithNube()
        settingsDownTo("Banker", "add-pet").click()
        chooseFile("demo-2.keel")
        text("Ese archivo no es una mascota.", 30_000)
        shell("settings put global animator_duration_scale 1")
        openWithPlum {
            containing("Contesta «Grrr» y suelta fuego.")
            text("Trae 4 cuadros")
            shot("a1-agregar-mascota")
            val before = picture("pet-stroll")
            val moved = (1..10).any {
                Thread.sleep(400)
                !picture("pet-stroll").sameAs(before)
            }
            assertTrue("It does not walk", moved)
        }
        shell("settings put global animator_duration_scale 0")
        downTo(By.res("remove-pet"))
        shot("a2-mascota-en-ajustes")
        tab("Cuentas")
        toTheTop()
        find(pet).click()
        shot("a3-mascota-en-cuentas")
    }

    @Test
    fun e_theirsHasAnEdgeInTheDarkIsThereOfflineAndIsTakenAway() {
        openWithPlum()
        tab("Cuentas")
        find(pet)
        assertFalse("On a light page it has no edge", soonHas(PALE))
        shell("cmd uimode night yes")
        Thread.sleep(2_000)
        assertTrue("On a dark page it has an edge", soonHas(PALE))
        shell("cmd connectivity airplane-mode enable")
        open()
        text("Wallet")
        assertTrue("Without a connection it is not there", soonHas(PALE))
        shot("a4-mascota-sin-conexion")
        shell("cmd connectivity airplane-mode disable")
        assertTrue(device.wait(Until.gone(By.res("offline")), 90_000))
        settingsDownTo("Banker", "remove-pet").click()
        text("Sí, quitar Plum").click()
        text("Plum se quitó")
        gone(By.res("pet-own-plum"))
        gone(pet)
        shot("a5-mascota-quitada")
    }
}
