package io.creies.keel.banker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

private const val EACH = 5_000L

/** Short and long, and of everything it can do. Two lines at most: the box does not change its height. */
private val ALWAYS = listOf(
    "Almuerzo, 25.000 en efectivo",
    "¿Cuánto llevo gastado este mes?",
    "Ayer pagué 48.000 de mercado con débito y 12.500 de taxi",
    "Pasé 200.000 del banco al efectivo",
    "¿En qué se me fue la plata el mes pasado, comparado con el anterior?",
    "Café, 6.500",
    "Compré unos audífonos de 180.000 a 3 cuotas con la tarjeta",
    "Me devolvieron 35.000 de la compra del lunes",
    "¿Qué tengo que pagar esta semana?",
    "Me pagaron 1.500.000 del trabajo de la semana pasada",
)
/** When it asks what a payment of the bank was. */
private val EXPLAINING = listOf(
    "Una suscripción de música",
    "El almuerzo con los del trabajo, va en Comida",
    "Un juego",
    "La recarga del celular, la pago todos los meses con esta tarjeta",
    "Mercado",
)
private val WITH_PHOTOS = listOf("Manda la foto de un recibo y dime con qué pagaste", "Una foto de la factura también sirve")
private val WITH_VOICE = listOf("O cuéntamelo con una nota de voz")

/** Another one every few seconds, while nothing is written. */
@Composable
fun rememberExample(isEmpty: Boolean, reads: Boolean, listens: Boolean, explains: Boolean): String {
    val list = remember(reads, listens, explains) { if (explains) EXPLAINING.shuffled() else (ALWAYS + (if (reads) WITH_PHOTOS else emptyList()) + (if (listens) WITH_VOICE else emptyList())).shuffled() }
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(isEmpty) {
        while (isEmpty) {
            delay(EACH)
            at++
        }
    }
    return list[at % list.size]
}
