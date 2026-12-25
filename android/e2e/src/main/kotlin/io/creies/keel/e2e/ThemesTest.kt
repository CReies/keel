package io.creies.keel.e2e

import androidx.test.uiautomator.By
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** How it looks, and how fast it opens with each theme. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ThemesTest : Looks() {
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
        downTo(By.text(MY_LOOK))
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
        downTo(By.text(MY_LOOK))
    }

    @Test
    fun c_pastel() = looksGood("pastel")

    @Test
    fun d_dots() = looksGood("dots")

    /** The last one: just started, the emulator is slower. */
    @Test
    fun e_startsFast() {
        open()
        text("Wallet")
        startsFast("Cold start")
    }
}
