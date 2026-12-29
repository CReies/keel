package io.creies.keel.bank.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.transactions.domain.TransactionKind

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

/** What says where and how much. It changes with how the money is written. */
private class Phrases(val money: BankMoney) {
    val any = Regex(money.pattern, RegexOption.IGNORE_CASE)
    val placeFirst = Regex("""\ben\s+(.+?)\s+por\s+(?:un\s+(?:valor|total|monto)\s+de\s+)?(${money.pattern})""", RegexOption.IGNORE_CASE)
    val moneyFirst =
        Regex("""(${money.pattern})\s+(?:en|a|de)\s+(.+?)(?=\s+(?:fue|ha\s+sido|qued[óo]|con\s+tu|con\s+la|desde|el\s+\d|se\s+\w+)(?!\p{L})|[.,;:!](?:\s|$)|$)""", RegexOption.IGNORE_CASE)
}

@Volatile
private var lastPhrases = Phrases(BankMoney.ofMain())

private fun phrases(): Phrases = BankMoney.ofMain().let { m -> lastPhrases.takeIf { it.money === m } ?: Phrases(m).also { lastPhrases = it } }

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

/** `CAFE LUNA` is read better as `Cafe Luna`. What already has lowercase letters stays as it is. */
fun tidyPlace(text: String): String {
    val clean = text.trim().trim('*', '-', '.', ',').replace(Regex("""\s+"""), " ")
    if (clean.any(Char::isLowerCase)) return clean
    return clean.split(' ').joinToString(" ") { w -> w.lowercase().replaceFirstChar(Char::uppercase) }
}

/** Understands a notification here, on the phone: nothing is sent anywhere to do it. */
fun readNotice(app: BankApp, title: String, text: String): Told {
    val all = "$title. $text"
    val ruled = app.rules.filter { it.isIn(all) }
    if (app.ignoresRest && ruled.isEmpty()) return Told.Nothing
    val phrases = phrases()
    val placeFirst = phrases.placeFirst.find(text) ?: phrases.placeFirst.find(all)
    val moneyFirst = if (placeFirst == null) phrases.moneyFirst.find(text) ?: phrases.moneyFirst.find(all) else null
    val money = placeFirst?.groupValues?.get(2) ?: moneyFirst?.groupValues?.get(1) ?: phrases.any.find(all)?.value
    val place = (placeFirst?.groupValues?.get(1) ?: moneyFirst?.groupValues?.get(2)).orEmpty()
    // A shop may be called «La Oferta»: its name does not count as what the bank says.
    val said = if (place.isEmpty()) all else all.replace(place, " ")
    if (NOT_DONE.containsMatchIn(said)) return Told.Nothing
    val amount = money?.let(::centsOf) ?: return Told.Nothing
    if (CARD_PAYMENT.containsMatchIn(said)) return Told.Unclear(amount)
    val back = GIVEN_BACK.containsMatchIn(said)
    val arrived = !back && ARRIVED.containsMatchIn(said)
    if (!back && !arrived && !SPENT.containsMatchIn(said)) return Told.Unclear(amount)
    // The name of the shop only decides when there is nothing else, and the notification would be ignored.
    val rule = ruled.find { it.isIn(said) } ?: ruled.firstOrNull()?.takeIf { app.ignoresRest }
    val source = rule?.source ?: app.label
    return Told.Moved(Movement(if (arrived) TransactionKind.Income else TransactionKind.Expense, back, amount, phrases.money.currencyOf(money), place.trim(), source))
}
