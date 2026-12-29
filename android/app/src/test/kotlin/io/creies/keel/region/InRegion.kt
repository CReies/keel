package io.creies.keel.region

import io.creies.keel.core.format.COLOMBIA
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.NumberStyle
import io.creies.keel.core.format.Region
import io.creies.keel.core.format.RegionView
import io.creies.keel.core.format.TransactionTax
import io.creies.keel.core.format.here
import org.junit.rules.TestWatcher
import org.junit.runner.Description

val MEXICO = Region("MX", Currency.MXN, "America/Mexico_City", NumberStyle.Point)
val CHILE = Region("CL", Currency.CLP, "America/Santiago", NumberStyle.Comma)
val PERU = Region("PE", Currency.PEN, "America/Lima", NumberStyle.Point, TransactionTax("ITF", "0.5"))
val SPAIN = Region("ES", Currency.EUR, "Europe/Madrid", NumberStyle.Space)

/** Whoever moves to another country in a test leaves everyone in Colombia again. */
class InRegion : TestWatcher() {
    fun move(r: Region) {
        here = RegionView(true, r, r.currency)
    }

    override fun finished(d: Description) {
        here = COLOMBIA
    }
}
