package io.creies.keel.e2e

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** The Banker, and what the notifications of the banks say. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class BankerTest : Phone() {
    @Test
    fun a_theBankerProposesAndTheUserConfirms() {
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
        containing("610.000")
    }

    @Test
    fun b_aVoiceNoteBecomesAProposal() {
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
        // With the lunch of the test before, or without it.
        find(By.text(Pattern.compile(".*6[02]3\\.000.*")))
    }

    private fun takePhoto() {
        val shutter = By.res(Pattern.compile(".*:id/shutter_button"))
        // The camera introduces itself the first time.
        for (i in 1..6) {
            if (device.wait(Until.findObject(shutter), 5_000) != null) break
            device.findObject(By.text(Pattern.compile("(?i)next|ok|allow|while using the app|siguiente")))?.click()
        }
        find(shutter).click()
        find(By.res(Pattern.compile(".*:id/done_button"))).click()
    }

    @Test
    fun c_aPhotoIsTakenAndSent() {
        open()
        text("Wallet")
        tab("Banker")
        tag("camera").click()
        takePhoto()
        find(By.desc("Foto 1"))
        shot("10-foto")
        tag("message").text = "Bread 3000 from Wallet"
        tag("send").click()
        tag("proposal")
        text("Bread")
    }

    /** Made up, with the shape of the ones of the bank. */
    private fun bankSays(id: Int, title: String, text: String) {
        val context = InstrumentationRegistry.getInstrumentation().context
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("bank", "Bank", NotificationManager.IMPORTANCE_LOW))
        manager.notify(id, Notification.Builder(context, "bank").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text).build())
    }

    @Test
    fun d_theBankerLearnsWhatThePaymentsOfTheBankAre() {
        open()
        text("Wallet")
        val allow = settingsDownTo("Alerts", "allow-notices")
        shot("19-activar-avisos")
        // It opens the settings of Android, where the user allows it.
        allow.click()
        gone(By.res("allow-notices"))
        shell("cmd notification allow_listener $APP/io.creies.keel.bank.Listener")
        shell("pm grant $APP android.permission.POST_NOTIFICATIONS")
        shell("pm grant io.creies.keel.e2e android.permission.POST_NOTIFICATIONS")
        device.pressHome()
        Thread.sleep(2_000)
        val paid = "Tu compra en MADE UP STORE por $ 12.345,67 fue exitosa. Consulta los detalles de tu compra en tus transacciones."
        bankSays(1, "Oferta", "Pide hoy y ahorra $ 9.000 en tu compra")
        bankSays(2, "RappiCard | Compra exitosa", paid)

        // The first time it asks, and the Banker takes the explanation.
        device.openNotification()
        val ask = text("¿Qué fue este pago?")
        shot("20-aviso")
        ask.click()
        tag("to-explain")
        shot("21-explicar")
        tag("message").text = "Game mods"
        tag("send").click()
        tag("proposal")
        containing("12.345,67")
        shot("22-propuesta")
        tag("confirm").click()
        containing("se guardan solos")
        gone(By.res("to-explain"))
        settingsDownTo("Money", "learned").click()
        text("Made Up Store")
        shot("23-aprendido")

        // The second time it records it and tells.
        device.pressHome()
        Thread.sleep(2_000)
        bankSays(3, "RappiCard | Compra exitosa", paid.replace("12.345,67", "8.000,00"))
        device.openNotification()
        val told = text("Gasto guardado: Game mods")
        shot("24-guardado-solo")
        told.click()
        tag("search").text = "Game"
        gone(By.text("Taxi"))
        assertEquals(2, device.findObjects(By.text("Game mods")).size)

        // Undone from the notification, it asks again. The same one is not repeated.
        device.pressHome()
        bankSays(4, "RappiCard | Compra exitosa", paid.replace("12.345,67", "7.310,00"))
        device.openNotification()
        text("Gasto guardado: Game mods")
        if (device.wait(Until.hasObject(By.text("Deshacer")), 3_000) != true) device.findObjects(By.res("android:id/expand_button")).forEach { runCatching { it.click() } }
        // Opened, those of the system may push it out of the screen.
        if (device.wait(Until.hasObject(By.text("Deshacer")), 3_000) != true) device.findObject(By.scrollable(true))?.scrollUntil(Direction.DOWN, Until.findObject(By.text("Deshacer")))
        text("Deshacer").click()
        // Android closes the notifications: that button asks for the lock of the phone, if it is locked.
        gone(By.text("Clear all"))
        device.openNotification()
        text("¿Qué fue este pago?")
        shot("25-deshecho")
        shell("cmd statusbar collapse")
        bankSays(5, "RappiCard", "Tu estado de cuenta por $ 80.000 está listo")
        open()
        tag("notices").click()
        text("Sin entender")
        assertEquals(1, device.findObjects(By.res("explain")).size)
        shot("26-por-revisar")
        tag("dismiss").click()
        gone(By.res("explain"))
        tag("dismiss").click()
        containing("No hay nada por revisar")
        tab("Movimientos")
        tag("search").text = "Game"
        gone(By.text("Taxi"))
        assertEquals(2, device.findObjects(By.text("Game mods")).size)
    }

    @Test
    fun e_aPhotoExplainedWithAVoiceNoteStaysWithTheTransaction() {
        open()
        text("Wallet")
        shell("pm grant $APP android.permission.RECORD_AUDIO")
        tab("Banker")
        tag("camera").click()
        takePhoto()
        find(By.desc("Foto 1"))
        tag("voice").click()
        containing("con 1 foto")
        Thread.sleep(2_000)
        shot("26-foto-y-voz")
        tag("send-voice").click()
        tag("proposal")
        text("Adjuntos")
        tag("confirm").click()
        text("Guardado")
        tab("Movimientos")
        containing("1 adjunto")
    }

    @Test
    fun f_aReceiptIsAttachedWhenRecording() {
        open()
        text("Wallet")
        tag("record").click()
        find(By.res("amount").focused(true))
        type("4000")
        // The amount keyboard covers the lower part of the form.
        device.pressBack()
        downTo(By.res("description")).text = "Printed paper"
        downTo(By.res("attach-camera")).click()
        takePhoto()
        tag("attach-camera")
        downTo(By.textContains("Foto 20"))
        shot("27-adjuntos")
        tag("save").click()
        text("Gasto guardado")
        tab("Movimientos")
        text("Printed paper").click()
        downTo(By.textContains("Foto 20"))
    }

    @Test
    fun g_anyAppIsReadWithItsOwnRules() {
        val bank = "io.creies.keel.e2e"
        shell("cmd notification allow_listener $APP/io.creies.keel.bank.Listener")
        shell("pm grant $bank android.permission.POST_NOTIFICATIONS")
        open()
        text("Wallet")
        settingsDownTo("Alerts", "choose-banks")
        // Android already allows it, but whoever is in may not have asked for it.
        device.findObject(By.res("allow-notices"))?.click()
        text("Ver por revisar")
        tag("choose-banks").click()
        tag("search-app")
        shot("28-bancos")
        tag("search-app").text = "made up"
        tag("reads-$bank").click()
        text("Las que lee")
        shot("28-bancos-elegido")
        tag("app-$bank").click()
        tag("add-rule").click()
        tag("words-0").text = "crédito, cupo"
        tag("account-0").click()
        text("Wallet").click()
        downTo(By.res("rest")).click()
        text("Ignorar").click()
        shot("28-bancos-reglas")
        tag("save").click()
        gone(By.res("save"))
        text("Wallet")
        device.pressHome()
        Thread.sleep(2_000)
        bankSays(11, "Made Up Bank", "Compraste $ 5.000 en OTHER PLACE")
        bankSays(12, "Made Up Bank", "Compraste $ 4.321 en MADE UP CAFE con tu tarjeta de crédito.")
        open()
        tag("notices").click()
        text("Made Up Cafe")
        text("Wallet")
        containing("Made Up Bank crédito")
        assertEquals("The other one is ignored", 1, device.findObjects(By.res("review")).size)
        shot("28-bancos-aviso")
        tag("dismiss").click()
        containing("No hay nada por revisar")
    }
}
