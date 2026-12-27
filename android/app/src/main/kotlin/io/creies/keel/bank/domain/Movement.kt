package io.creies.keel.bank.domain

import io.creies.keel.BuildConfig
import io.creies.keel.core.format.Currency
import io.creies.keel.transactions.domain.TransactionKind

/** The apps whose notifications are read. All the others are ignored without looking inside. */
enum class BankApp(val id: String, val label: String) {
    Nu("com.nu.production", "Nu"),
    Rappi("com.grability.rappi", "Rappi");

    companion object {
        /** The tests post theirs from their own app, which only the test build listens to. */
        fun of(id: String): BankApp? = entries.find { it.id == id } ?: Rappi.takeIf { BuildConfig.TEST_NOTICES.isNotEmpty() && id == BuildConfig.TEST_NOTICES }
    }
}

/** What a notification says that happened with the money. */
data class Movement(
    val kind: TransactionKind,
    val refund: Boolean,
    /** In cents. */
    val amount: Long,
    val currency: Currency,
    /** Where, as the bank writes it. */
    val place: String,
    /** The product it belongs to: each one is an account in Keel. */
    val source: String,
)

sealed interface Told {
    class Moved(val movement: Movement) : Told

    /** It talks about money, but not in a way that is known. The user decides. */
    class Unclear(val amount: Long?) : Told

    /** Offers, codes, declined purchases. */
    data object Nothing : Told
}

private const val NUMBER = """\d[\d.,]*"""
private const val MONEY = """(?:(?:US\$|USD|COP|EUR|€|\$)\s*$NUMBER(?:\s*(?:USD|COP|EUR)\b)?|$NUMBER\s*(?:USD|COP|EUR|pesos)\b)"""
private val ANY_MONEY = Regex(MONEY, RegexOption.IGNORE_CASE)
private val DIGITS = Regex(NUMBER)
private val PLACE_FIRST = Regex("""\ben\s+(.+?)\s+por\s+(?:un\s+(?:valor|total|monto)\s+de\s+)?($MONEY)""", RegexOption.IGNORE_CASE)
private val MONEY_FIRST =
    Regex("""($MONEY)\s+(?:en|a|de)\s+(.+?)(?=\s+(?:fue|ha\s+sido|qued[óo]|con\s+tu|con\s+la|desde|el\s+\d|se\s+\w+)(?!\p{L})|[.,;:!](?:\s|$)|$)""", RegexOption.IGNORE_CASE)

private fun words(vararg w: String) = Regex("""(?<!\p{L})(?:${w.joinToString("|")})""", RegexOption.IGNORE_CASE)

/** It did not happen, has not happened yet or is an advertisement. */
private val NOT_DONE = words(
    "rechaz", "declin", "negad", "fallid", """no\s+(?:fue|pud|se\s+pud|se\s+hizo|se\s+complet)""", "intento", "c[óo]digo", "clave", "aprueba", "autoriza\\b",
    "vence", "pr[óo]xim", "recuerda", "cup[óo]n", "descuento", "oferta", "gratis", "ahorra", "promo", "gana\\b", "aprovecha", "sorteo", """hasta\s+(?:el\s+)?\d+\s*%""",
)
private val GIVEN_BACK = words("devoluci", "reembols", "revers", "devolvi")
private val ARRIVED = words("recibiste", """te\s+envi(?:ó|o|aron)(?!\p{L})""", """te\s+transfiri""", """te\s+lleg""")

/** Paying the card moves money between two accounts of the user: it is not an expense. */
private val CARD_PAYMENT = words("""recibimos\s+(?:tu|el)\s+pago""", """pago\s+(?:de|a)\s+tu\s+tarjeta""", """pagaste\s+tu\s+(?:tarjeta|factura)""")
private val SPENT = words("compra\\b", "compraste", "pagaste", "gastaste", "enviaste", "transferiste", "retiraste", """retiro\s+(?:exitoso|aprobado|realizado)""", """retiro\s+(?:por|de|en)""", """pago\s+(?:exitoso|aprobado|realizado|por|en)""")

private val RAPPI_PRODUCT = Regex("""Rappi\s?(Card|Pay|Cuenta)""", RegexOption.IGNORE_CASE)
private val CREDIT = words("cr[ée]dito", "cuotas?\\b")
private val DEBIT = words("d[ée]bito", """cuenta\s+(?:nu|de\s+ahorros)""", """tu\s+cuenta""", "cajita")

/** `12.345,67`, `12,345.67`, `1.250.000` or `45,900`: the last mark is the decimal one unless three digits follow it. */
fun centsOf(text: String): Long? {
    val number = DIGITS.find(text)?.value?.trimEnd('.', ',') ?: return null
    val mark = number.indexOfLast { it == '.' || it == ',' }
    val decimals = if (mark < 0) "" else number.substring(mark + 1)
    val isDecimal = decimals.length in 1..2 && number.count { it == number[mark] } == 1
    val whole = (if (isDecimal) number.take(mark) else number).filter(Char::isDigit).ifEmpty { "0" }
    if (whole.length > 13) return null
    return (whole.toLong() * 100 + if (isDecimal) decimals.padEnd(2, '0').toLong() else 0).takeIf { it > 0 }
}

private fun currencyOf(money: String) = when {
    money.contains("US", ignoreCase = true) -> Currency.USD
    money.contains("EUR", ignoreCase = true) || '€' in money -> Currency.EUR
    else -> Currency.COP
}

/** `CAFE LUNA` is read better as `Cafe Luna`. What already has lowercase letters stays as it is. */
fun tidyPlace(text: String): String {
    val clean = text.trim().trim('*', '-', '.', ',').replace(Regex("""\s+"""), " ")
    if (clean.any(Char::isLowerCase)) return clean
    return clean.split(' ').joinToString(" ") { w -> w.lowercase().replaceFirstChar(Char::uppercase) }
}

/** Understands a notification here, on the phone: nothing is sent anywhere to do it. */
fun readNotice(app: BankApp, title: String, text: String): Told {
    val all = "$title. $text"
    val product = RAPPI_PRODUCT.find(all)?.groupValues?.get(1)
    // Rappi is mostly a shop: only what its bank says matters.
    if (app == BankApp.Rappi && product == null) return Told.Nothing
    val placeFirst = PLACE_FIRST.find(text) ?: PLACE_FIRST.find(all)
    val moneyFirst = if (placeFirst == null) MONEY_FIRST.find(text) ?: MONEY_FIRST.find(all) else null
    val money = placeFirst?.groupValues?.get(2) ?: moneyFirst?.groupValues?.get(1) ?: ANY_MONEY.find(all)?.value
    val place = (placeFirst?.groupValues?.get(1) ?: moneyFirst?.groupValues?.get(2)).orEmpty()
    // A shop may be called «La Oferta»: its name does not count as what the bank says.
    val said = if (place.isEmpty()) all else all.replace(place, " ")
    if (NOT_DONE.containsMatchIn(said)) return Told.Nothing
    val amount = money?.let(::centsOf) ?: return Told.Nothing
    if (CARD_PAYMENT.containsMatchIn(said)) return Told.Unclear(amount)
    val back = GIVEN_BACK.containsMatchIn(said)
    val arrived = !back && ARRIVED.containsMatchIn(said)
    if (!back && !arrived && !SPENT.containsMatchIn(said)) return Told.Unclear(amount)
    val source = when {
        product != null -> "Rappi${product.lowercase().replaceFirstChar(Char::uppercase)}"
        CREDIT.containsMatchIn(said) -> "Nu crédito"
        DEBIT.containsMatchIn(said) -> "Nu cuenta"
        else -> app.label
    }
    return Told.Moved(Movement(if (arrived) TransactionKind.Income else TransactionKind.Expense, back, amount, currencyOf(money), place.trim(), source))
}
