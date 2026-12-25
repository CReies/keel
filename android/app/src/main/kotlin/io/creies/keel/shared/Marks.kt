package io.creies.keel.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import io.creies.keel.api.AccountKind
import io.creies.keel.api.Category
import io.creies.keel.api.CategoryKind
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.theme.palette
import io.creies.keel.panel.HUES
import io.creies.keel.panel.placeOf

/** The drawing and the color of a category. Without a hue it has a neutral color. */
class Mark(val icon: ImageVector, val hue: Int? = null, val isIncome: Boolean = false, /** Its card, in the theme that gives each one a color. */ val soft: Int = 0)

/** The categories every Keel starts with. The ones made by the user take the drawing of their main one. */
private fun iconOf(id: String): ImageVector? = when (id) {
    "cotidianos" -> Pictures.Cart
    "domicilios-y-salidas" -> Pictures.Drink
    "mercado" -> Pictures.Cart
    "transporte" -> Pictures.Bus
    "compras" -> Pictures.Bag
    "comida" -> Pictures.Meal
    "hogar" -> Pictures.House
    "aseo-y-hogar" -> Pictures.Clean
    "internet" -> Pictures.Wifi
    "servicios" -> Pictures.Power
    "vivienda" -> Pictures.House
    "bienestar" -> Pictures.Health
    "mascotas" -> Pictures.Pet
    "cuidado-personal" -> Pictures.Scissors
    "salud" -> Pictures.Pill
    "ocio" -> Pictures.Film
    "suscripciones-y-celular" -> Pictures.Phone
    "viajes" -> Pictures.Plane
    "educacion" -> Pictures.Study
    "juegos" -> Pictures.Game
    "entretenimiento" -> Pictures.Film
    "compromisos" -> Pictures.Give
    "regalos-y-donaciones" -> Pictures.Gift
    "familia" -> Pictures.People
    "financieros" -> Pictures.Percent
    "impuestos" -> Pictures.Receipt
    "comisiones" -> Pictures.Percent
    "intereses" -> Pictures.Percent
    "gmf" -> Pictures.Receipt
    "ingresos" -> Pictures.Work
    "rendimientos" -> Pictures.Growth
    else -> null
}

/** Each main category has a color, the one it has in the pie, and its subcategories share it. */
fun marksOf(categories: List<Category>): Map<String, Mark> {
    val known = categories.associateBy { it.id }
    return categories.associate { c ->
        val main = known[c.parentId] ?: c
        val icon = iconOf(c.id) ?: iconOf(main.id) ?: Pictures.Tag
        c.id to if (c.kind == CategoryKind.Income) Mark(icon, isIncome = true) else placeOf(main, categories).let { Mark(icon, it % HUES, soft = (it - 1).coerceAtLeast(0)) }
    }
}

fun iconOf(kind: AccountKind): ImageVector = when (kind) {
    AccountKind.Bank -> Pictures.Bank
    AccountKind.Wallet -> Pictures.Phone
    AccountKind.Cash -> Pictures.Cash
    AccountKind.Platform -> Pictures.Wallet
    AccountKind.Card -> Pictures.Card
    AccountKind.Investment -> Pictures.Growth
    AccountKind.Loan -> Pictures.Loan
}

@Composable
fun MarkBadge(mark: Mark?, modifier: Modifier = Modifier, fallback: ImageVector = Pictures.Tag) {
    val p = palette
    val color = when {
        mark == null -> p.muted
        mark.isIncome -> p.income
        else -> mark.hue?.let(p.hues::get) ?: p.muted
    }
    Badge(mark?.icon ?: fallback, color, modifier)
}
