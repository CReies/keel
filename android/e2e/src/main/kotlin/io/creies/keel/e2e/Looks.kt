package io.creies.keel.e2e

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

/** To look at Keel with each of its themes. */
abstract class Looks : Phone() {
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
    protected fun looksGood(theme: String) {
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
}
