package io.creies.keel.e2e

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** Getting in, the PIN and getting out. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EntryTest : Phone() {
    @Test
    fun a_logsIn() {
        forget()
        start()
        tag("address").text = "http://10.0.2.2:8787"
        shot("01-entrar")
        tag("other-way").click()
        tag("code")
        shot("01-con-codigo")
        tag("other-way").click()
        gone(By.res("code"))
        tag("user").text = "admin"
        tag("password").text = "not this one"
        tag("enter").click()
        tag("error")
        logIn()
        shot("02-crear-pin")
    }

    /** As it also happens to whoever comes from a version without a PIN. */
    @Test
    fun b_thePhoneProvesWhoChoosesThePin() {
        forget()
        start()
        logIn()
        shell("locksettings set-pin $PHONE_PIN")
        try {
            start()
            assertNull("Anyone could choose the PIN", device.wait(Until.findObject(By.text("Crea un PIN")), 3_000))
            type(PHONE_PIN)
            shell("input keyevent 66")
            text("Crea un PIN")
        } finally {
            shell("locksettings clear --old $PHONE_PIN")
        }
        typePin()
        text("Repite el PIN")
        typePin("1111")
        tag("pin-problem")
        typePin()
        text("Repite el PIN")
        typePin()
        text("Wallet")
        shot("03-cuentas")
        containing("630.000")
    }

    @Test
    fun c_asksForThePin() {
        open()
        text("Wallet")
        start()
        assertNull("It opened without asking", device.wait(Until.findObject(By.text("Wallet")), 2_000))
        shot("18-pin")
        typePin("1111")
        tag("pin-problem")
        typePin()
        text("Wallet")
        // Away for a moment, it does not ask again.
        device.pressHome()
        shell("am start -W -n $ACTIVITY")
        text("Wallet")
    }

    @Test
    fun d_theShortcutOpensTheForm() {
        open()
        text("Wallet")
        assertTrue(shell("dumpsys shortcut $APP").contains("Registrar un movimiento"))
        open("-a", "io.creies.keel.RECORD")
        find(By.res("amount").focused(true))
    }

    @Test
    fun e_thePinIsOptional() {
        open()
        text("Wallet")
        settings("Alerts")
        downTo(By.res("asks-pin")).click()
        text("Escribe tu PIN actual")
        typePin()
        text("Keel ya no pide PIN")
        start()
        text("Wallet")
        settings("Alerts")
        downTo(By.res("asks-pin")).click()
        choosePin()
        downTo(By.res("asks-pin"))
    }

    @Test
    fun f_logsOutAndForgets() {
        open()
        text("Wallet")
        settingsDownTo("Account", "log-out").click()
        tag("address")
        start()
        tag("address")
        assertNull(device.findObject(By.text("Wallet")))
    }

    @Test
    fun g_tooManyWrongPinsCloseIt() {
        open()
        text("Wallet")
        start()
        for (left in 9 downTo 1) {
            typePin("1111")
            // Each answer empties what was typed.
            if (left <= 5) containing(if (left == 1) "queda" else "quedan $left") else tag("pin-problem")
            Thread.sleep(600)
        }
        typePin("1111")
        tag("address")
    }
}
