package io.creies.keel.bank

import io.creies.keel.bank.domain.BankMoney
import io.creies.keel.core.format.Currency
import io.creies.keel.region.InRegion
import io.creies.keel.region.MEXICO
import io.creies.keel.region.PERU
import io.creies.keel.region.SPAIN
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BankMoneyTest {
    @get:Rule val region = InRegion()

    /** The first amount in a text, with its currency. */
    private fun read(text: String): String? {
        val money = BankMoney.ofMain()
        return Regex(money.pattern, RegexOption.IGNORE_CASE).find(text)?.value?.let { "$it ${money.currencyOf(it)}" }
    }

    @Test
    fun `a sign that many countries share is of the main currency`() {
        assertEquals("$ 45.000 COP", read("Compra por $ 45.000 en Tienda"))
        assertEquals("45.000 pesos COP", read("Pagaste 45.000 pesos"))
        region.move(MEXICO)
        assertEquals("$450.00 MXN", read("Compra por $450.00 en Tienda"))
        assertEquals("COP 45.000 COP", read("Compra por COP 45.000"))
    }

    @Test
    fun `where money is not written with it, it is the dollar`() {
        region.move(PERU)
        assertEquals("$ 25.00 USD", read("Consumo de $ 25.00"))
        assertEquals("S/ 80.50 PEN", read("Consumo de S/ 80.50 en Tienda"))
        assertEquals("80 soles PEN", read("Yapeaste 80 soles"))
        region.move(SPAIN)
        assertEquals("$ 25 USD", read("Compra de $ 25"))
        assertEquals("12,50 € EUR", read("Compra de 12,50 €"))
    }

    @Test
    fun `what says which one it is rules`() {
        assertEquals("US$ 12.50 USD", read("Compra por US$ 12.50"))
        assertEquals("USD$ 12.50 USD", read("Compra por USD$ 12.50"))
        assertEquals("$ 25 dólares USD", read("Compra por $ 25 dólares"))
        assertEquals("€ 9,99 EUR", read("Compra por € 9,99"))
    }

    @Test
    fun `other words with a number are not money`() {
        assertEquals(null, read("Entraste al TOP 10, con tu cupo 500 y la mesa Q 3"))
    }
}
