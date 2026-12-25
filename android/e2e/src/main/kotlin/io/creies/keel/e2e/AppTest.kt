package io.creies.keel.e2e

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

private const val APP = "io.creies.keel.prueba"
private const val ACTIVITY = "$APP/io.creies.keel.MainActivity"
private const val SHOTS = "/sdcard/Pictures/keel"
/** Of the phone, and of the app. */
private const val PHONE_PIN = "1234"
private const val MY_LOOK = "Mi mar"
private const val PIN = "2580"
private const val PATIENCE = 15_000L

/** The app as it is delivered, against a real Keel with made-up data (`android/e2e/server.ts`). One after another: the first one logs in. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AppTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun shell(command: String): String = device.executeShellCommand(command).trim()
    private fun shot(name: String) {
        device.waitForIdle(2_000)
        // The splash screen and the movements fade away.
        Thread.sleep(700)
        shell("mkdir -p $SHOTS")
        shell("screencap -p $SHOTS/$name.png")
    }

    @get:Rule
    val onFailure = object : TestWatcher() {
        override fun failed(e: Throwable, d: Description) {
            shot("failed-${d.methodName}")
            Log.e("KeelE2E", d.methodName, e)
        }

        override fun finished(d: Description) {
            shell("cmd connectivity airplane-mode disable")
        }
    }

    private fun find(what: BySelector, patience: Long = PATIENCE): UiObject2 =
        device.wait(Until.findObject(what), patience) ?: throw AssertionError("Not on the screen: $what")
    private fun tag(name: String) = find(By.res(name))
    private fun text(t: String, patience: Long = PATIENCE) = find(By.text(t), patience)
    private fun containing(t: String, patience: Long = PATIENCE) = find(By.textContains(t), patience)
    /** Between finding it and touching it, the screen may be drawn again: with another theme everything is. */
    private fun tap(what: BySelector) {
        for (i in 1..4) {
            try {
                return find(what).click()
            } catch (_: StaleObjectException) {
                Thread.sleep(400)
            }
        }
        find(what).click()
    }

    private fun gone(what: BySelector) = assertTrue("Still on the screen: $what", device.wait(Until.gone(what), PATIENCE))
    private fun type(t: String) {
        shell("input text ${t.replace(" ", "%s")}")
    }

    private fun start(vararg extra: String) {
        shell("am force-stop $APP")
        // A test that failed may have left the notifications open.
        shell("cmd statusbar collapse")
        shell("am start -W ${extra.joinToString(" ")} -n $ACTIVITY")
    }

    private fun typePin(pin: String = PIN) = pin.forEach { tag("digit-$it").click() }

    private fun open(vararg extra: String) {
        start(*extra)
        typePin()
    }

    private fun logIn() {
        tag("address").text = "http://10.0.2.2:8787"
        tag("user").text = "admin"
        tag("password").text = "a made-up password"
        tag("enter").click()
        text("Crea un PIN")
    }

    private fun choosePin() {
        text("Crea un PIN")
        typePin()
        text("Repite el PIN")
        typePin()
    }

    private fun tab(name: String) = tap(By.text(name))

    /** Once the last screen has finished leaving: its button is also there until then. */
    private fun back() {
        Thread.sleep(600)
        find(By.desc(Pattern.compile("Volver|Cerrar"))).click()
    }

    @Test
    fun a1_logsIn() {
        // On a slow emulator, the launcher may stop responding and cover the app with its warning.
        shell("settings put global hide_error_dialogs 1")
        shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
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
    fun a2_thePhoneProvesWhoChoosesThePin() {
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
    fun b1_recordsAnExpense() {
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
    fun b2_movementsAreFoundAndEdited() {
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
    fun c1_offlineItWaitsAndArrivesOnce() {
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
    fun d1_theBankerProposesAndTheUserConfirms() {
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
        containing("600.000")
    }

    @Test
    fun d2_aVoiceNoteBecomesAProposal() {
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
        containing("593.000")
    }

    @Test
    fun d3_aPhotoIsTakenAndSent() {
        open()
        text("Wallet")
        tab("Banker")
        tag("camera").click()
        val shutter = By.res(Pattern.compile(".*:id/shutter_button"))
        // The camera introduces itself the first time.
        for (i in 1..6) {
            if (device.wait(Until.findObject(shutter), 5_000) != null) break
            device.findObject(By.text(Pattern.compile("(?i)next|ok|allow|while using the app|siguiente")))?.click()
        }
        find(shutter).click()
        find(By.res(Pattern.compile(".*:id/done_button"))).click()
        find(By.desc("Foto 1"))
        shot("10-foto")
        tag("message").text = "Bread 3000 from Wallet"
        tag("send").click()
        tag("proposal")
        text("Bread")
    }

    @Test
    fun d4_thePanelDrawsAndOpensWhatItShows() {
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

    /** Made up, with the shape of the ones of the bank. */
    private fun bankSays(id: Int, title: String, text: String) {
        val context = InstrumentationRegistry.getInstrumentation().context
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("bank", "Bank", NotificationManager.IMPORTANCE_LOW))
        manager.notify(id, Notification.Builder(context, "bank").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text).build())
    }

    private fun settings(part: String) {
        tab("Cuentas")
        tap(By.text("Ajustes"))
        downTo(By.res("settings-$part")).click()
        gone(By.res("settings-$part"))
    }

    private fun settingsDownTo(part: String, name: String): UiObject2 {
        settings(part)
        // It arrives after the page opens, and moves what is under it.
        if (part == "Account") tag("session")
        return downTo(By.res(name))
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

    @Test
    fun d5_theBankerLearnsWhatThePaymentsOfTheBankAre() {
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

    /** Down to something in the screen there is, once the one before has finished leaving: it may also scroll. */
    private fun downTo(what: BySelector): UiObject2 {
        for (i in 1..3) {
            Thread.sleep(600)
            // A short form does not scroll.
            device.findObject(what)?.takeIf { it.visibleBounds.bottom < device.displayHeight - 350 }?.let { return it }
            // The list may change while it moves, when what Keel answers arrives.
            try {
                // If everything fits, there is nothing to go down through.
                val screen = device.wait(Until.findObject(By.scrollable(true)), 3_000) ?: return find(what)
                val found = screen.scrollUntil(Direction.DOWN, Until.findObject(what)) ?: continue
                // Half hidden at the bottom, the tap would land on the bar.
                if (found.visibleBounds.bottom < screen.visibleBounds.bottom - 150) return found
                screen.scroll(Direction.DOWN, 0.3f)
                Thread.sleep(300)
                device.findObject(what)?.let { return it }
            } catch (_: StaleObjectException) {
            }
        }
        throw AssertionError("Not on the screen: $what")
    }
/** Little by little: a long part may go by between two looks. */
    private fun down(list: String, what: BySelector): UiObject2 {
        repeat(40) {
            device.findObject(what)?.let { return it }
            try {
                tag(list).scroll(Direction.DOWN, 0.35f)
            } catch (_: StaleObjectException) {
            }
        }
        throw AssertionError("Not in $list: $what")
    }
    private fun toTheTop() {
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

    @Test
    fun d6_theCardsSayWhatIsLeftAndWhatIsDue() {
        shell("settings put global animator_duration_scale 1")
        open()
        text("Wallet")
        downTo(By.text("Debo pagar pronto"))
        downTo(By.res("calendar"))
        shot("27-pagar-pronto")
        downTo(By.res("cards-link")).click()
        tag("card")
        shot("28-tarjetas")
        tag("card").click()
        tag("pay")
        containing("mañana")
        shot("29-tarjeta")
        down("card-page", By.res("cutoff"))
        text("Último corte")
        find(By.desc("Corte siguiente")).click()
        text("Próximo corte")
        shot("30-cortes")
        down("card-page", By.res("simulate")).text = "3000000"
        down("card-page", By.textContains("Deuda después del pago"))
        shot("31-simular")
        down("card-page", By.text("Laptop"))
        shot("32-cuotas")
        tag("configure").click()
        text("Configurar tarjeta")
        shot("33-configurar")
        shell("settings put global animator_duration_scale 0")
    }

    /** Opens the app, which leaves the work for the morning, and does not wait for it. */
    private fun remindNow() {
        open()
        text("Wallet")
        // A moment after opening.
        Thread.sleep(6_000)
        device.pressHome()
        val left = shell("dumpsys jobscheduler $APP").lines().filter { "JOB " in it && APP in it }
        val jobs = left.mapNotNull { Regex("""u\d+a\d+/(\d+):""").find(it)?.groupValues?.get(1) }.toSet()
        assertTrue("Nothing is left for the morning: $left", jobs.isNotEmpty())
        jobs.forEach { Log.i("KeelE2E", "Job $it: " + shell("cmd jobscheduler run -f -n androidx.work.systemjobscheduler $APP $it")) }
        device.openNotification()
        text("Hoy vence Internet", 30_000)
    }

    @Test
    fun d7_itRemindsTheDayBefore() {
        shell("pm grant $APP android.permission.POST_NOTIFICATIONS")
        InstrumentationRegistry.getInstrumentation().context.getSystemService(NotificationManager::class.java).cancelAll()
        remindNow()
        text("Mañana vence el pago de Rainbow Card")
        shot("34-aviso-vence")
        // Several together open the calendar. Each one, its own screen.
        text("Hoy vence Internet").click()
        tag("calendar-page")
        remindNow()
        val due = By.res("android:id/title").text("Mañana vence el pago de Rainbow Card")
        if (!device.hasObject(due)) find(By.res("android:id/expand_button")).click()
        find(due).click()
        tag("pay")
    }

    @Test
    fun d8_whatIsPaidOfflineIsNotDueAndArrivesOnce() {
        open()
        text("Wallet")
        shell("cmd connectivity airplane-mode enable")
        downTo(By.res("schedules")).click()
        tag("pending")
        shot("35-programados")
        tag("confirm").click()
        text("Registrar Internet")
        shot("36-confirmar")
        tag("save").click()
        containing("1 movimiento por enviar")
        gone(By.res("pending"))
        back()
        downTo(By.res("cards-link")).click()
        tag("card").click()
        tag("pay-card").click()
        tag("save").click()
        tag("waiting-payment")
        text("El mínimo está pagado.")
        containing("2 movimientos por enviar")
        shot("37-pagada-sin-conexion")

        shell("cmd connectivity airplane-mode disable")
        assertTrue(device.wait(Until.gone(By.res("offline")), 90_000))
        gone(By.res("waiting-payment"))
        text("El mínimo está pagado.")
        gone(By.textContains("por enviar"))
        // The page of the card has a button with the same name as the tab.
        tab("Cuentas")
        // It comes back to where it was left.
        text("Ajustes")
        Thread.sleep(600)
        tab("Movimientos")
        for (name in listOf("Internet", "Pago Rainbow Card")) {
            tag("search").text = name
            gone(By.text("Taxi"))
            // In the list, not in the box where it was typed.
            val row = By.text(name).clazz("android.widget.TextView")
            find(row)
            assertEquals(1, device.findObjects(row).size)
        }
    }

    @Test
    fun d9_aScheduleIsCreatedChangedAndDeleted() {
        open()
        text("Wallet")
        downTo(By.res("schedules")).click()
        tag("add-schedule").click()
        tag("name").text = "Books"
        tag("amount").text = "45000"
        downTo(By.res("subscription")).click()
        shot("38-programar")
        // What is missing is told next to the button, even with its field out of sight.
        find(By.scrollable(true)).scroll(Direction.UP, 3f)
        tag("name").text = ""
        tag("save").click()
        tag("incomplete")
        tag("name").text = "Books"
        gone(By.res("incomplete"))
        tag("save").click()
        tag("change-price")
        containing("45.000")
        shot("39-programado")
        tag("change-price").click()
        tag("amount").text = "50000"
        tag("save").click()
        gone(By.res("save"))
        containing("50.000")
        down("schedule-page", By.res("pause")).click()
        down("schedule-page", By.res("resume")).click()
        down("schedule-page", By.res("pause"))
        down("schedule-page", By.res("delete-schedule")).click()
        tag("schedule-list")
        gone(By.text("Books"))
        find(By.desc("Calendario")).click()
        tag("calendar-page")
        containing("Por pagar:")
        shot("40-calendario")
        down("calendar-page", By.text("Internet"))
        shot("41-calendario-lista")
        find(By.desc("Mes siguiente")).click()
        down("calendar-page", By.text("Gym"))
        shot("42-mes-siguiente")
    }

    /** From an open list of choices. */
    private fun pick(field: String, option: String) {
        downTo(By.res(field)).click()
        if (device.wait(Until.findObject(By.text(option)), 2_000) == null) device.findObjects(By.scrollable(true)).last().scrollUntil(Direction.DOWN, Until.findObject(By.text(option)))
        text(option).click()
        gone(By.text(option).clickable(true))
    }

    @Test
    fun da_aGoalKeepsMoneyAside() {
        open()
        text("Wallet")
        downTo(By.res("goals"))
        shot("43-planes")
        tag("goals").click()
        tag("add-goal").click()
        tag("name").text = "Bicycle"
        tag("amount").text = "1200000"
        shot("44-objetivo-nuevo")
        tag("save").click()
        tag("goal-page")
        down("goal-page", By.res("share-goal")).click()
        tag("share-0").text = "100000"
        shot("45-reparto")
        tag("save").click()
        gone(By.res("save"))
        containing("100.000")
        shot("46-objetivo")
        back()
        tag("goal")
        shot("47-objetivos")
    }

    @Test
    fun db_aBudgetSaysWhatIsLeft() {
        open()
        text("Wallet")
        downTo(By.res("budgets")).click()
        tag("add-budget").click()
        pick("category", "Mercado")
        tag("amount").text = "600000"
        shot("48-presupuesto-nuevo")
        tag("save").click()
        tag("budget")
        containing("Es lo que te queda")
        shot("49-presupuestos")
    }

    @Test
    fun dc_aLoanGoesDownWithEachPayment() {
        open()
        text("Wallet")
        downTo(By.res("loans")).click()
        tag("add-loan").click()
        tag("name").text = "Somebody"
        downTo(By.res("amount")).text = "500000"
        shot("50-prestamo-nuevo")
        tag("save").click()
        tag("pay-loan")
        shot("51-prestamo")
        tag("pay-loan").click()
        downTo(By.res("amount")).text = "100000"
        tag("save").click()
        gone(By.res("save"))
        containing("400.000")
        shot("52-prestamo-abonado")
    }

    @Test
    fun dd_aCdtSaysWhatItEarns() {
        open()
        text("Wallet")
        downTo(By.res("investments")).click()
        tag("add-cdt").click()
        tag("name").text = "CDT 90"
        tag("holder-name").text = "Made Up Bank"
        tag("amount").text = "2000000"
        downTo(By.res("rate")).text = "9,5"
        downTo(By.res("days-90")).click()
        shot("53-cdt-nuevo")
        tag("save").click()
        tag("cdt-page")
        down("cdt-page", By.text("Recibes al vencer"))
        shot("54-cdt")
        back()
        tag("portfolio")
        containing("Made Up Bank")
        shot("55-inversiones")
    }

    @Test
    fun de_anAccountIsCreatedAndReconciled() {
        open()
        text("Wallet")
        downTo(By.res("add-account")).click()
        tag("name").text = "Piggy"
        downTo(By.res("amount")).text = "80000"
        shot("56-cuenta-nueva")
        tag("save").click()
        gone(By.res("save"))
        toTheTop()
        downTo(By.text("Piggy")).click()
        tag("reconcile-link").click()
        tag("bank-balance").text = "75000"
        tag("difference")
        shot("57-cuadrar-diferencia")
        down("reconcile", By.res("adjust")).click()
        toTheTop()
        tag("matches")
        tag("close").click()
        containing("Ya está cuadrada")
        shot("58-cuadrada")
    }

    @Test
    fun df_theCardStatementIsTyped() {
        open()
        text("Wallet")
        downTo(By.res("cards-link")).click()
        tag("card").click()
        down("card-page", By.res("cutoff"))
        down("card-page", By.res("type-statement")).click()
        tag("minimum").text = "150000"
        tag("total").text = "900000"
        shot("59-extracto")
        tag("save").click()
        gone(By.res("save"))
        down("card-page", By.res("type-statement")).click()
        downTo(By.res("remove-statement")).click()
        gone(By.res("save"))
    }

    @Test
    fun dg_categoriesAndBackups() {
        open()
        text("Wallet")
        settingsDownTo("Money", "categories")
        shot("60-ajustes-datos")
        tag("categories").click()
        tag("add-category").click()
        tag("name").text = "Aquarium"
        shot("61-categoria-nueva")
        tag("save").click()
        gone(By.res("save"))
        down("category-list", By.text("Aquarium"))
        shot("62-categorias")
        settingsDownTo("Data", "backups").click()
        tag("copy-now").click()
        text("Copia guardada")
        find(By.text("Descargar"))
        shot("63-copias")
        settingsDownTo("Banker", "banker-settings").click()
        tag("provider")
        shot("64-banker-ajustes")
        back()
        downTo(By.res("discord")).click()
        find(By.desc("Volver"))
        shot("65-discord")
    }

    /** In the screen of Android that chooses files. */
    private fun chooseFile(name: String) {
        val file = By.text(name)
        if (device.wait(Until.findObject(file), 8_000) == null) {
            find(By.desc("Show roots")).click()
            // The drawer and the list have to stop moving.
            Thread.sleep(1_500)
            find(By.text("Downloads")).click()
        }
        find(file)
        Thread.sleep(1_500)
        find(file).click()
    }

    @Test
    fun dh_aStatementWithAPasswordIsReadInThePhone() {
        open()
        text("Wallet")
        settingsDownTo("Data", "import").click()
        tag("choose-files")
        shot("66-importar")
        tag("choose-files").click()
        chooseFile("statement.pdf")
        find(By.res("pdf-password"), 60_000).text = "000"
        tag("open-pdf").click()
        text("No abre con esa contraseña.")
        shot("67-contrasena")
        tag("pdf-password").text = "123456"
        tag("open-pdf").click()
        tag("create-Nequi").click()
        text("Importar 3 movimientos")
        shot("68-revisar")
        tag("import-now").click()
        text("Entraron 3 movimientos")
        containing("coincide con el banco")
        shot("69-importado")
        tag("finish-import").click()
        tag("undo-import").click()
        tag("undo-import-yes").click()
        containing("Deshecha.")
        shot("70-deshecha")
    }

    @Test
    fun di_theWidgetOpensWhatEachButtonSays() {
        open()
        text("Wallet")
        settingsDownTo("Look", "widget").click()
        tag("style-Keel")
        shot("73-estilos")
        tag("place-widget").click()
        // The words of the launcher.
        find(By.text(Pattern.compile("(?i)add to home screen|add automatically|add")).clickable(true)).click()
        Thread.sleep(2_000)
        fun onHome(name: String): UiObject2 {
            device.pressHome()
            Thread.sleep(1_000)
            // It may have been left on the next page.
            if (device.wait(Until.findObject(By.text(name)), 5_000) == null) device.swipe(device.displayWidth * 9 / 10, device.displayHeight / 2, device.displayWidth / 10, device.displayHeight / 2, 20)
            return text(name)
        }
        onHome("Transferir")
        shot("71-widget")
        // With the app closed. Stopping it by force would take the widget away, and while it listens to the notifications Android keeps it alive.
        shell("cmd notification disallow_listener $APP/io.creies.keel.bank.Listener")
        Thread.sleep(2_000)
        shell("am kill $APP")
        assertEquals("", shell("pidof $APP"))
        onHome("Ingreso").click()
        typePin()
        find(By.res("amount").focused(true))
        type("1234")
        shot("72-desde-el-widget")
        tag("save").click()
        text("Ingreso guardado")
        onHome("Banker").click()
        tag("message")
        settingsDownTo("Look", "widget").click()
        for (style in listOf("Phone", "Black", "Circles")) {
            downTo(By.res("style-$style")).click()
            Thread.sleep(1_000)
            device.pressHome()
            find(if (style == "Circles") By.desc("Transferir") else By.text("Transferir"))
            shot("74-widget-$style")
            // Not away for long enough to be asked for the PIN.
            if (style != "Circles") shell("am start -W -n $ACTIVITY")
        }
        val sides = listOf("Gasto", "Ingreso", "Transferir", "Banker").map { find(By.desc(it)).visibleBounds }
        assertEquals("All the same", 1, sides.map { it.width() to it.height() }.distinct().size)
        shell("cmd uimode night yes")
        Thread.sleep(2_000)
        shot("75-widget-oscuro")
        shell("cmd uimode night no")
        Thread.sleep(2_000)
        // Without words, each one still says what it is.
        find(By.desc("Gasto")).click()
        find(By.res("amount").focused(true))
    }

    @Test
    fun e1_asksForThePin() {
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
    fun e2_theShortcutOpensTheForm() {
        assertTrue(shell("dumpsys shortcut $APP").contains("Registrar un movimiento"))
        open("-a", "io.creies.keel.RECORD")
        find(By.res("amount").focused(true))
    }

    /** The mode, below the themes. */
    private fun choose(mode: String) {
        downTo(By.text(mode)).click()
        device.wait(Until.findObject(By.text(mode).checked(true)), 2_000)
        Thread.sleep(800)
    }

    @Test
    fun f1_settings() {
        open()
        text("Wallet")
        fun shots(look: String) {
            tab("Cuentas")
            tap(By.text("Ajustes"))
            tag("settings-System")
            shot("80-ajustes-$look")
            for (part in listOf("Account", "Look", "Money", "Banker", "Alerts", "Data", "System")) {
                settings(part)
                if (part == "Account") tag("session")
                shot("81-$part-$look")
            }
        }
        shots("claro")
        settings("Look")
        choose("Oscuro")
        shots("oscuro")
        tab("Cuentas")
        text("Wallet")
        shot("12-cuentas-oscuro")
        tap(By.desc("Ocultar montos"))
        text("•••••")
        tap(By.desc("Mostrar montos"))
        settings("Look")
        choose("Automático")
        back()
        containing("modo automático")
        // The next test stops the app by force: what was chosen has to be written.
        Thread.sleep(1_000)
    }

    /** The emulator is slower than a phone: it only warns of a big step back. */
    private fun startsFast(name: String) {
        val times = List(7) {
            shell("am force-stop $APP")
            Thread.sleep(1_000)
            Regex("""TotalTime: (\d+)""").find(shell("am start -W -n $ACTIVITY"))!!.groupValues[1].toInt()
        }.sorted()
        Log.i("KeelE2E", "$name: median ${times[3]} ms of $times")
        assertTrue("$name of $times", times[3] < 3_000)
    }

    @Test
    fun f2_startsFast() = startsFast("Cold start")

    @Test
    fun f3_sendsWithTheAppClosed() {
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

    @Test
    fun f4_thePinIsOptional() {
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

    /** The later tests find it again: for the guest it is not there, and a phone that starts over gets it from Keel. */
    @Test
    fun f5_aThemeOfTheirOwn() {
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

    /** Each theme that comes with Keel, on the screens where it changes the most. It ends with the one they made. */
    @Test
    fun f6_theThemesOfKeel() {
        open()
        text("Wallet")
        fun use(look: String) {
            settings("Look")
            downTo(By.res(look)).click()
            text("Usar este tema")
            if (look != "look-mine") shot("a0-$look")
            tag("save").click()
            text("En uso")
        }
        fun screens(name: String) {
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
            tag("panel").scrollUntil(Direction.DOWN, Until.findObject(By.res("pie")))
            tag("panel").scroll(Direction.DOWN, 0.3f)
            Thread.sleep(1_000)
            shot("$name-5-torta")
            tag("panel").scrollUntil(Direction.DOWN, Until.findObject(By.text("Te quedó")))
            shot("$name-6-mes-a-mes")
            tag("record").click()
            find(By.res("amount").focused(true))
            type("45900")
            shot("$name-7-registrar")
            back()
        }
        for (theme in listOf("pastel", "dots")) {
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
        }
        use("look-mine")
        // The emulator is not always as fast: this one tells whether it was the theme.
        startsFast("Cold start with their own, again")
        typePin()
        text("Wallet")
    }

    private fun hasMyLook(): Boolean {
        settings("Look")
        text("Keel")
        return device.wait(Until.findObject(By.text(MY_LOOK)), 5_000) != null
    }

    @Test
    fun g1_logsOutAndForgets() {
        open()
        text("Wallet")
        settingsDownTo("Account", "log-out").click()
        tag("address")
        start()
        tag("address")
        assertNull(device.findObject(By.text("Wallet")))
    }

    @Test
    fun g2_tooManyWrongPinsCloseIt() {
        start()
        logIn()
        choosePin()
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

    /** Two people, one after the other, on the same phone. */
    @Test
    fun g3_eachPersonHasTheirOwn() {
        start()
        logIn()
        choosePin()
        text("Wallet")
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
    fun g4_comesFromTheVersionBefore() {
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
