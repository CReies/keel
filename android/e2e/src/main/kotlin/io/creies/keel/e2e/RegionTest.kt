package io.creies.keel.e2e

import androidx.test.uiautomator.By
import org.junit.Test

/** The country of the person, and what depends on it. */
class RegionTest : Phone() {
    @Test
    fun aCountryWritesEverythingItsWay() {
        open()
        text("Wallet")
        settingsDownTo("Money", "region")
        shot("90-ajustes-finanzas")
        tag("region").click()
        tag("country").click()
        tag("country-search").text = "chil"
        tap(By.text("Chile"))
        find(By.desc("Moneda principal: Peso chileno (CLP)"))
        find(By.desc("Zona horaria: Santiago"))
        shot("91-pais")
        tag("main-currency").click()
        tag("main-currency-search").text = "peso mex"
        shot("92-moneda")
        tap(By.text("Peso mexicano (MXN)"))
        find(By.desc("Moneda principal: Peso mexicano (MXN)"))
        tag("save").click()
        gone(By.res("save"))
        containing("Chile, pesos")
        tab("Cuentas")
        containing("COP")
        shot("93-cuentas-otro-pais")
        // The accounts are the same ones, with the name that tells their currency apart.
        downTo(By.text("Pesos colombianos"))
        downTo(By.text("Wallet"))
        shot("94-cuentas-en-otra-moneda")
        // It is also there before Keel answers.
        open()
        containing("COP")
    }
}
