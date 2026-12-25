package io.creies.keel.e2e

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** How it looks, and how fast it opens with each theme. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ThemesTest : Phone() {
    @Test
    fun b_aThemeOfTheirOwn() {
        open()
        text("Wallet")
        settings("Look")
        shot("90-temas")
        tag("look-keel").click()
        tag("accent-teal").click()
        shot("91-personalizar")
        // Without using it, everything stays.
        back()
        text("En uso")
        gone(By.text("Tuyo"))
        tag("look-keel").click()
        tag("accent-any").click()
        find(By.desc("Tono de acento"))
        downTo(By.res("accent-code")).text = "#ffe600"
        tag("accent-note")
        shot("92-otro-color")
        downTo(By.res("paper-mist")).click()
        downTo(By.res("chart-plum")).click()
        downTo(By.res("save-as")).click()
        downTo(By.res("new-look-name")).text = MY_LOOK
        shot("93-guardar-tema")
        tag("save").click()
        containing("quedó en tus temas")
        text(MY_LOOK)
        shot("94-temas-propio")
        tab("Cuentas")
        text("Wallet")
        shot("95-cuentas-propio")
        tab("Panel")
        tag("pace")
        shot("96-panel-propio")
        shell("cmd uimode night yes")
        Thread.sleep(2_000)
        tag("pace")
        shot("97-panel-propio-oscuro")
        tab("Cuentas")
        text("Wallet")
        shot("98-cuentas-propio-oscuro")
        shell("cmd uimode night no")
        Thread.sleep(1_000)
        startsFast("Cold start with a theme of their own")
        typePin()
        text("Wallet")
        settings("Look")
        text(MY_LOOK)
    }

    private fun use(look: String) {
        settings("Look")
        downTo(By.res(look)).click()
        text("Usar este tema")
        if (look != "look-keel") shot("a0-$look")
        tag("save").click()
        text("En uso")
    }

    private fun screens(name: String) {
        tab("Cuentas")
        // It is still where it was left.
        toTheTop()
        text("Wallet")
        shot("$name-1-cuentas")
        downTo(By.text("Debo pagar pronto"))
        shot("$name-2-pagar-pronto")
        downTo(By.res("loans"))
        shot("$name-3-planes")
        tab("Panel")
        tag("panel")
        toTheTop()
        tag("pace")
        shot("$name-4-panel")
        downTo(By.text("Torta")).click()
        tag("panel").inside().scrollUntil(Direction.DOWN, Until.findObject(By.res("pie")))
        tag("panel").inside().scroll(Direction.DOWN, 0.3f)
        Thread.sleep(1_000)
        shot("$name-5-torta")
        tag("panel").inside().scrollUntil(Direction.DOWN, Until.findObject(By.text("Te quedó")))
        shot("$name-6-mes-a-mes")
        tag("record").click()
        find(By.res("amount").focused(true))
        type("45900")
        shot("$name-7-registrar")
        back()
    }

    /** Each theme that comes with Keel, on the screens where it changes the most. */
    private fun looksGood(theme: String) {
        open()
        text("Wallet")
        use("look-$theme")
        screens("a1-$theme-claro")
        shell("cmd uimode night yes")
        Thread.sleep(2_000)
        screens("a2-$theme-oscuro")
        shell("cmd uimode night no")
        Thread.sleep(1_000)
        startsFast("Cold start with $theme")
        typePin()
        text("Wallet")
        use("look-keel")
        // The emulator is not always as fast: this one tells whether it was the theme.
        startsFast("Cold start with Keel, after $theme")
    }

    @Test
    fun c_pastel() = looksGood("pastel")

    @Test
    fun d_dots() = looksGood("dots")

    @Test
    fun e_neon() = looksGood("neon")

    @Test
    fun f_glass() = looksGood("glass")

    /** The last one: just started, the emulator is slower. */
    @Test
    fun g_startsFast() {
        open()
        text("Wallet")
        startsFast("Cold start")
    }
}
