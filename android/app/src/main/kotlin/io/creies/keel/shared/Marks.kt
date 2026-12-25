package io.creies.keel.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.api.AccountKind
import io.creies.keel.api.Category
import io.creies.keel.api.CategoryKind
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

/** A drawing in a circle. It only accompanies a name: whoever does not see it misses nothing. */
@Composable
fun Badge(icon: ImageVector, color: Color, modifier: Modifier = Modifier, solid: Boolean = false, size: Dp = 38.dp) {
    val p = palette
    val f = finish
    val shape = if (f.cards == Cards.Plain || f.cards == Cards.Line) CircleShape else RoundedCornerShape(minOf(f.corners.badge, size * 0.36f))
    val lit = f.cards == Cards.Lit && !solid
    // With a single accent, a list is not full of it.
    val outlined = f.cards == Cards.Line && !solid
    Box(modifier.size(size).then(if (lit) Modifier.border(f.border, color, shape) else if (outlined) Modifier.border(f.border, p.border, shape) else Modifier.background(if (solid) color else color.copy(alpha = 0.15f), shape)), Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.54f), if (solid) p.onHue else if (outlined && color != p.muted) p.ink else color)
    }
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
