package io.creies.keel.e2e

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Assert.assertFalse
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** Accounts, goals, budgets, loans and investments. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PlansTest : Phone() {
    /** From an open list of choices. */
    private fun pick(field: String, option: String) {
        downTo(By.res(field)).click()
        if (device.wait(Until.findObject(By.text(option)), 2_000) == null) device.findObjects(By.scrollable(true)).last().scrollUntil(Direction.DOWN, Until.findObject(By.text(option)))
        text(option).click()
        gone(By.text(option).clickable(true))
    }

    @Test
    fun a_aGoalKeepsMoneyAside() {
        open()
        text("Wallet")
        downTo(By.res("goals"))
        shot("43-planes")
        tag("goals").click()
        tag("add-goal").click()
        tag("name").text = "Bicycle"
        tag("amount").text = "1200000"
        shot("44-objetivo-nuevo")
        downTo(By.res("add-stage")).click()
        downTo(By.res("stage-0")).text = "500000"
        tag("save").click()
        tag("goal-page")
        containing("Próxima etapa")
        down("goal-page", By.text("Etapas"))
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
    fun b_aBudgetSaysWhatIsLeft() {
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
    fun c_aLoanGoesDownWithEachPayment() {
        open()
        text("Wallet")
        downTo(By.res("loans")).click()
        tag("add-loan").click()
        tag("name").text = "Somebody"
        downTo(By.res("amount")).text = "500000"
        downTo(By.res("installment")).text = "100000"
        shot("50-prestamo-nuevo")
        tag("save").click()
        tag("pay-loan")
        containing("Quedan 5 cuotas")
        shot("51-prestamo")
        tag("pay-loan").click()
        downTo(By.res("amount")).text = "100000"
        tag("save").click()
        gone(By.res("save"))
        containing("400.000")
        containing("Quedan 4 cuotas")
        shot("52-prestamo-abonado")
        back()
        tag("installments").click()
        down("installments-page", By.textContains("Somebody"))
    }

    @Test
    fun d_aCdtSaysWhatItEarns() {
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
        tap(By.res("platform"))
        tag("investment-page")
        back()
        // The search of the funds is one tap away.
        tap(By.res("add-fund"))
        tag("fund-search")
        shot("55-buscar-fondo")
    }

    @Test
    fun e_anAccountIsCreatedAndReconciled() {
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
    fun f_whatWasTypedForAnAccountIsNotInAnother() {
        open()
        text("Wallet").click()
        tag("reconcile-link").click()
        tag("bank-balance").text = "12345"
        tag("difference")
        back()
        tag("reconcile-link")
        back()
        downTo(By.text("South Bank")).click()
        tag("reconcile-link").click()
        text("Cuadrar South Bank")
        val typed = tag("bank-balance").text.orEmpty()
        assertFalse("The balance of the other account: $typed", typed.filter(Char::isDigit) == "12345")
    }
}
