package io.creies.keel.e2e

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** Several people in one phone, and who comes from when there was only one. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PeopleTest : Phone() {
    private fun hasMyLook(): Boolean {
        settings("Look")
        // It is still where it was left.
        toTheTop()
        text("Keel")
        return try {
            downTo(By.text(MY_LOOK))
            true
        } catch (_: AssertionError) {
            false
        }
    }

    /** One of their own, to look for it later. */
    private fun makeALook() {
        settings("Look")
        toTheTop()
        tag("look-keel").click()
        tag("accent-teal").click()
        downTo(By.res("save-as")).click()
        downTo(By.res("new-look-name")).text = MY_LOOK
        tag("save").click()
        containing("quedó en tus temas")
        // Until Keel has it.
        Thread.sleep(3_000)
    }

    /** Offline: it waits in the phone. */
    private fun recordOffline(amount: String, description: String) {
        shell("cmd connectivity airplane-mode enable")
        tag("record").click()
        find(By.res("amount").focused(true))
        type(amount)
        // The rest of the form is under the keyboard.
        device.pressBack()
        tag("description").text = description
        tag("save").click()
        containing("1 movimiento por enviar")
    }

    private fun arrivedOnce(description: String) {
        gone(By.textContains("por enviar"))
        tab("Movimientos")
        tag("search").text = description
        gone(By.text("Taxi"))
        val row = By.text(description).clazz("android.widget.TextView")
        find(row)
        assertEquals(1, device.findObjects(row).size)
    }

    /** Two people, one after the other, on the same phone. */
    @Test
    fun a_eachPersonHasTheirOwn() {
        open()
        text("Wallet")
        makeALook()
        settingsDownTo("System", "users").click()
        tag("invite").click()
        tag("invited-name").text = "guest"
        shot("82-invitar")
        tag("save").click()
        val code = tag("invitation-code").text
        shot("83-codigo")
        tag("code-done").click()
        text("Falta que use su código")
        shot("84-usuarios")
        text("guest").click()
        tag("renew-code")
        shot("85-usuario")

        // The administrator leaves with something still to be sent.
        tab("Cuentas")
        recordOffline("2000", "Not of the guest")
        start()
        text("Olvidé mi PIN").click()
        text("Cerrar sesión").click()
        tag("waiting")
        shot("86-entrar-con-pendientes")
        shell("cmd connectivity airplane-mode disable")
        // Until the network is back.
        Thread.sleep(8_000)

        tag("other-way").click()
        tag("code").text = code
        tag("password").text = "short"
        tag("enter").click()
        containing("Le faltan caracteres")
        tag("password").text = "another made-up password"
        tag("enter").click()
        choosePin()
        containing("tu usuario es «guest»")
        shot("87-invitado")
        assertNull("The accounts of someone else", device.findObject(By.text("Wallet")))
        assertNull("The transactions of someone else", device.findObject(By.textContains("por enviar")))
        text("Agregar cuenta").click()
        tag("name").text = "Guest savings"
        downTo(By.res("amount")).text = "50000"
        tag("save").click()
        gone(By.res("save"))
        text("Guest savings")
        assertFalse("The themes of someone else", hasMyLook())
        settings("System")
        assertNull("Only for the administrator", device.wait(Until.findObject(By.res("users")), 2_000))
        settingsDownTo("Account", "log-out").click()

        tag("waiting")
        logIn()
        choosePin()
        text("Wallet")
        assertNull("The accounts of someone else", device.findObject(By.text("Guest savings")))
        assertTrue("Their theme is not there", hasMyLook())
        tab("Cuentas")
        arrivedOnce("Not of the guest")
        settingsDownTo("System", "users").click()
        text("Con acceso")
    }

    /** Over the last version with a single user: what it left waiting is of the administrator. */
    @Test
    fun b_comesFromTheVersionBefore() {
        open()
        text("Wallet")
        if (!hasMyLook()) makeALook()
        val now = shell("pm path $APP").lines().first().removePrefix("package:")
        shell("cp $now /data/local/tmp/keel.apk")
        assertEquals("Success", shell("pm uninstall $APP"))
        assertEquals("Success", shell("pm install /data/local/tmp/before.apk"))
        start()
        tag("address").text = "http://10.0.2.2:8787"
        tag("password").text = "a made-up password"
        tag("enter").click()
        choosePin()
        text("Wallet")
        // Both in the same emulator: from one run to another the time changes too much to compare.
        startsFast("Cold start of the version before")
        typePin()
        text("Wallet")
        recordOffline("1500", "From before")
        shell("am force-stop $APP")
        assertEquals("Success", shell("pm install -r /data/local/tmp/keel.apk"))
        open()
        text("Wallet")
        containing("1 movimiento por enviar")
        shell("cmd connectivity airplane-mode disable")
        assertTrue(device.wait(Until.gone(By.res("offline")), 90_000))
        arrivedOnce("From before")
        // Now it knows who that was.
        settings("Account")
        find(By.res("my-name").text("admin"))
        shot("88-actualizada")
        assertTrue("Their theme did not arrive", hasMyLook())
        startsFast("Cold start after updating")
    }
}
