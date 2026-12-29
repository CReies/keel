package io.creies.keel.e2e

import android.app.NotificationManager
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** The cards, what is due and what repeats. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class CardsTest : Phone() {
    @Test
    fun a_theCardsSayWhatIsLeftAndWhatIsDue() {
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
        down("card-page", By.text("Compras a cuotas"))
        down("card-page", By.text("Laptop"))
        shot("32-cuotas")
        down("card-page", By.res("cutoff"))
        text("Último corte")
        find(By.desc("Corte siguiente")).click()
        text("Próximo corte")
        shot("30-cortes")
        down("card-page", By.res("simulate")).text = "3000000"
        down("card-page", By.textContains("Deuda después del pago"))
        shot("31-simular")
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
    fun b_itRemindsTheDayBefore() {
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
    fun c_whatIsPaidOfflineIsNotDueAndArrivesOnce() {
        open()
        text("Wallet")
        // If this test runs alone, wait for the first download before disconnecting.
        downTo(By.res("installments")).click()
        tag("installments-page")
        back()
        toTheTop()
        shell("cmd connectivity airplane-mode enable")
        openSchedules()
        tag("pending")
        shot("35-programados")
        tag("confirm").click()
        text("Registrar Internet")
        shot("36-confirmar")
        tag("save").click()
        containing("1 movimiento por enviar")
        gone(By.res("pending"))
        // To the calendar, and from it to the accounts.
        back()
        back()
        downTo(By.res("cards-link")).click()
        tap(By.res("installments"))
        down("installments-page", By.textContains("Laptop"))
        back()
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

    /** The list of schedules is reached from the calendar. */
    private fun openSchedules() {
        downTo(By.res("calendar")).click()
        tag("schedules").click()
    }

    /** How the calendar names a day, with whatever it has. */
    private fun dayStarting(date: LocalDate): Pattern =
        Pattern.compile(Pattern.quote(date.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-CO")))) + "(:.*)?")

    @Test
    fun d_aScheduleIsCreatedChangedAndDeleted() {
        open()
        text("Wallet")
        openSchedules()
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
        back()
        tag("calendar-page")
        shot("40-calendario")
        // Today is chosen: what was recorded today and what is scheduled for it are listed together.
        down("calendar-page", By.text("Electricity"))
        down("calendar-page", By.text("Internet"))
        shot("41-calendario-lista")
        calendarToTheTop()
        // The day it is where the made-up person lives, not on the emulator.
        val today = LocalDate.now(ZoneId.of("America/Bogota"))
        if (today.dayOfMonth > 1) {
            find(By.desc(dayStarting(today.minusDays(1)))).click()
            down("calendar-page", By.text("Taxi"))
            calendarToTheTop()
        }
        find(By.desc("Mes siguiente")).click()
        // At the end of a month there may be nothing left to pay in it.
        containing("Por pagar:")
        // It repeats every month from four days from now.
        val gym = today.plusDays(4).let { if (YearMonth.from(it) == YearMonth.from(today)) it.plusMonths(1) else it }
        find(By.desc(dayStarting(gym))).click()
        down("calendar-page", By.text("Gym"))
        shot("42-mes-siguiente")
        calendarToTheTop()
        theGridMovesTheMonth(YearMonth.from(today).plusMonths(1))
    }

    /** A finger going down over the grid would go to the month before: this one starts below it. */
    private fun calendarToTheTop() {
        repeat(3) {
            device.swipe(device.displayWidth / 2, device.displayHeight * 65 / 100, device.displayWidth / 2, device.displayHeight * 9 / 10, 20)
            Thread.sleep(600)
        }
    }

    /** The finger on the grid changes the month, and a day of the month beside goes to it. */
    private fun theGridMovesTheMonth(shown: YearMonth) {
        fun named(month: YearMonth) = month.format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", Locale.forLanguageTag("es-CO"))).replaceFirstChar { it.uppercase() }
        containing(named(shown))
        tag("month-grid").swipe(Direction.UP, 0.7f)
        containing(named(shown.plusMonths(1)))
        Thread.sleep(600)
        tag("month-grid").swipe(Direction.DOWN, 0.7f)
        containing(named(shown))
        Thread.sleep(600)
        shot("43-mes-vecinos")
        // Unless it starts on a Monday, the last day of the month before is in its first week.
        if (shown.atDay(1).dayOfWeek != DayOfWeek.MONDAY) {
            find(By.desc(dayStarting(shown.atDay(1).minusDays(1)))).click()
            containing(named(shown.minusMonths(1)))
        }
    }

    @Test
    fun e_theCardStatementIsTyped() {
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
}
