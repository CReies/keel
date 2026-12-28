package io.creies.keel.core.network

import io.creies.keel.core.format.listed
import io.creies.keel.core.format.shortDate
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.serialization.Serializable

/** What Keel answers when something fails: a code and, for some, its data. */
@Serializable
data class ErrorDetail(
    val code: String,
    val min: Int? = null,
    val max: Int? = null,
    val seconds: Long? = null,
    val category: String? = null,
    val kind: TransactionKind? = null,
    val name: String? = null,
    val account: String? = null,
    val date: String? = null,
    val currency: String? = null,
    val sites: List<String> = emptyList(),
)

/** The codes that never come from Keel. */
const val OFFLINE = "offline"
const val CERTIFICATE = "certificate"
/** A date of a schedule that already had another amount: in `account`, the one it has. */
const val RECORDED_OTHERWISE = "recorded_otherwise"
/** Another transaction may be the one of that date. */
const val SIMILAR = "similar"

class ApiError(val code: String, message: String, val detail: ErrorDetail? = null) : Exception(message) {
    constructor(detail: ErrorDetail) : this(detail.code, errorText(detail), detail)
}

/** The session is no longer valid, or it is of someone else: what is on this phone cannot be shown nor sent with it. */
val ApiError.closes get() = code == "no_session" || code == "other_user"

fun messageOf(e: Throwable): String = (e as? ApiError)?.message ?: "Algo falló en la aplicación. Intenta de nuevo."

/** The text shown for each code the API answers. The same ones as the web. */
fun errorText(e: ErrorDetail): String = when (e.code) {
    "password_too_short" -> "La contraseña debe tener al menos ${e.min} caracteres."
    "too_many_attempts" -> "Demasiados intentos. Prueba de nuevo en ${e.seconds} segundos."
    "category_mismatch" -> "La categoría «${e.category}» no corresponde a un ${if (e.kind == TransactionKind.Income) "ingreso" else "gasto"}."
    "account_without_transactions" -> "«${e.name}» no tiene movimientos."
    "money_already_recorded" -> "En esa cuenta ya hay un movimiento igual del ${date(e)}. Ábrelo y conviértelo en transferencia con la cuenta de inversión; aquí elige que el dinero está en la inversión."
    "goal_over_assigned" -> "«${e.account}» no tiene tanto dinero sin objetivo."
    "loan_money_recorded" -> "En esa cuenta ya hay un movimiento igual del ${date(e)}. Si es el mismo, elige que ya está en tus movimientos."
    RECORDED_OTHERWISE -> "${e.name} del ${date(e)} ya estaba registrado por ${e.account}. Si el monto es otro, corrígelo en ese movimiento."
    SIMILAR -> "Ya hay un movimiento parecido del ${date(e)}. Revisa si es el mismo."
    "plugin_new_sites" -> "Ese plugin ahora pregunta a ${e.sites.listed()}, que no has aceptado. Ciérralo y ábrelo otra vez para revisarlo."
    "too_many_companions" -> "Puedes tener hasta ${e.max} mascotas tuyas. Quita una antes de agregar otra."
    "quote_currency" -> "Ese precio está en ${e.currency} y la cuenta, en otra moneda."
    "not_enough_units" -> "No alcanzan las unidades que tenías el ${date(e)}."
    else -> TEXTS[e.code] ?: "El servidor no respondió bien. Intenta de nuevo."
}

private fun date(e: ErrorDetail) = e.date?.let(::shortDate).orEmpty()

private val TEXTS = mapOf(
    "admin_only" to "Solo quien administra este Keel puede hacer eso.",
    "other_user" to "En este celular entró otra persona. Entra de nuevo.",
    "user_inactive" to "Tu usuario está desactivado. Habla con quien administra este Keel.",
    "user_name_taken" to "Ya hay un usuario con ese nombre.",
    "user_not_found" to "Ese usuario no existe.",
    "account_archived" to "La cuenta está archivada. Reactívala para usarla.",
    "account_changed" to "La cuenta cambió desde otro dispositivo. Revisa la versión actual.",
    "account_has_balance" to "La cuenta todavía tiene saldo. Transfiérelo o ajústalo antes de archivarla.",
    "account_has_investments" to "La cuenta tiene CDT o inversiones: debe seguir siendo de inversión.",
    "asset_has_operations" to "Primero elimina sus compras, ventas y dividendos.",
    "asset_name_taken" to "Ya hay una inversión con ese nombre en la cuenta.",
    "asset_not_found" to "Esa inversión no existe.",
    "cdt_closed" to "Ese CDT ya terminó. Deshaz el cierre para cambiarlo.",
    "cdt_has_payments" to "Con esos datos no cuadran los intereses que ya registraste.",
    "cdt_not_found" to "Ese CDT no existe.",
    "cdt_payment_not_pending" to "Ese pago de intereses no está pendiente.",
    "cdt_payments_pending" to "Primero registra los intereses pendientes.",
    "cdt_renewed" to "Ese CDT se renovó. Elimina primero el nuevo.",
    "future_investment" to "La fecha no puede ser futura.",
    "invalid_cdt_terms" to "Revisa el capital, la tasa y las fechas del CDT.",
    "invalid_operation" to "Revisa las unidades, el monto y la comisión.",
    "invalid_price" to "Escribe un precio mayor que cero.",
    "investment_changed" to "Esto cambió desde otro dispositivo. Revisa la versión actual.",
    "not_an_investment" to "Elige una cuenta de tipo inversión.",
    "prices_unavailable" to "La fuente de precios no responde. Puedes escribir el precio a mano.",
    "budget_exceeds_parent" to "Las subcategorías no pueden sumar más que el presupuesto de su categoría principal.",
    "emergency_fund_exists" to "Ya tienes un fondo de emergencia en esa moneda.",
    "goal_changed" to "El objetivo cambió desde otro dispositivo. Revisa la versión actual.",
    "goal_closed" to "Ese objetivo ya terminó. Vuelve a abrirlo para cambiarlo.",
    "goal_not_found" to "Ese objetivo no existe.",
    "invalid_goal" to "Revisa la meta del objetivo y dónde está su dinero.",
    "future_date" to "La fecha no puede ser futura.",
    "invalid_loan" to "La fecha límite no puede ser anterior al préstamo.",
    "loan_changed" to "El préstamo cambió desde otro dispositivo. Revisa la versión actual.",
    "loan_currency" to "Esa cuenta tiene otra moneda.",
    "loan_has_movements" to "El préstamo ya tiene abonos o cuotas programadas. Quítalos primero, o archívalo cuando quede en cero.",
    "loan_not_found" to "Ese préstamo no existe.",
    "loan_overpaid" to "Es más de lo que falta. Si parte fue interés, escríbelo aparte.",
    "loan_pending" to "Todavía falta dinero por pagar en ese préstamo.",
    "account_name_taken" to "Ya hay una cuenta con ese nombre.",
    "account_not_found" to "Esa cuenta no existe.",
    "actual_too_large" to "La base de Actual es demasiado grande.",
    "too_many_rows" to "El archivo tiene demasiadas filas. Pártelo en varios.",
    "amount_not_positive" to "Escribe un monto mayor que cero.",
    "amount_too_large" to "El monto supera el máximo permitido.",
    "amounts_mismatch" to "En la misma moneda, lo que sale debe ser igual a lo que llega.",
    "assistant_busy" to "El Banker todavía está respondiendo. Espera a que termine.",
    "assistant_interrupted" to "Keel se reinició antes de responder.",
    "assistant_key_rejected" to "El proveedor no aceptó la clave. Revísala en los ajustes del Banker.",
    "assistant_limit" to "Llegaste al tope del mes.",
    "assistant_model_not_found" to "El proveedor no encuentra ese modelo. Revisa su nombre en los ajustes del Banker.",
    "assistant_no_credit" to "La cuenta de tu proveedor no tiene saldo disponible.",
    "assistant_no_photos" to "El modelo elegido no entiende fotos. Escríbelo o cambia el modelo en los ajustes del Banker.",
    "assistant_no_voice" to "Las notas de voz no están disponibles con lo que configuraste. Actívalas en los ajustes del Banker.",
    "assistant_not_accepted" to "Hace falta tu permiso para enviar los mensajes al proveedor.",
    "assistant_off" to "El Banker no está configurado.",
    "assistant_refused" to "El modelo no quiso responder ese mensaje. Prueba a decirlo de otra forma.",
    "assistant_unavailable" to "El proveedor del Banker no respondió. Intenta de nuevo en un momento.",
    "conversation_not_found" to "Esa conversación ya no existe.",
    "file_not_found" to "Ese archivo ya no existe.",
    "file_too_large" to "El archivo pesa más de 10 MB.",
    "file_not_supported" to "Ese archivo no es una foto o un audio que Keel pueda leer.",
    "nothing_heard" to "No se entendió nada en el audio. Grábalo de nuevo.",
    "discord_off" to "Todavía no hay un bot de Discord.",
    "telegram_off" to "Todavía no hay un bot de Telegram.",
    "discord_token_rejected" to "Discord no aceptó ese token. Cópialo de nuevo.",
    "telegram_token_rejected" to "Telegram no aceptó ese token. Cópialo de nuevo.",
    "discord_unavailable" to "Discord no respondió. Intenta de nuevo en un momento.",
    "telegram_unavailable" to "Telegram no respondió. Intenta de nuevo en un momento.",
    "proposal_closed" to "Esa propuesta ya se resolvió.",
    "proposal_expired" to "Esa propuesta venció. Vuelve a pedirla.",
    "proposal_not_found" to "Esa propuesta ya no existe.",
    "provider_not_allowed" to "Esa dirección no está entre los proveedores permitidos.",
    "service_not_local" to "Solo se admiten direcciones de tu propia red, como http://192.168.1.5:11434.",
    "voice_key_missing" to "La voz usa otro servicio: escribe también su clave.",
    "backup_not_found" to "Esa copia no existe.",
    "batch_size" to "Selecciona entre 1 y 500 movimientos.",
    "card_not_configured" to "Primero configura el cupo y el corte de la tarjeta.",
    "card_payment_scheduled" to "El pago de la tarjeta ya sale solo en el calendario, con lo que toque cada mes.",
    "category_has_children" to "Esa categoría tiene subcategorías. Muévelas antes de ponerla dentro de otra.",
    "category_name_taken" to "Ya hay una categoría con ese nombre.",
    "category_not_allowed" to "Solo los ingresos y los gastos llevan categoría.",
    "category_not_found" to "Esa categoría no existe.",
    "csv_columns_not_found" to "No se reconocen columnas de fecha y monto en este archivo.",
    "date_out_of_range" to "La fecha debe estar entre 1990 y 2100.",
    "difference_remains" to "Todavía hay una diferencia. Resuélvela o ajústala.",
    "future_closing" to "No se puede cerrar una fecha futura.",
    "future_statement" to "Ese corte todavía no ha llegado.",
    "import_not_found" to "Esa importación no existe o ya se deshizo.",
    "internal" to "Ocurrió un error en el servidor. Revisa sus registros.",
    "invalid_card_terms" to "Revisa el cupo, el corte y el pago de la tarjeta.",
    "invalid_data" to "Los datos enviados no tienen el formato esperado.",
    "invalid_date" to "La fecha no es válida.",
    "invalid_id" to "El identificador no es válido.",
    "invalid_installments" to "Las cuotas deben estar entre 1 y 120.",
    "invalid_page" to "La página solicitada no es válida.",
    "invalid_parent_category" to "Elige una categoría principal del mismo tipo.",
    "invalid_statement" to "Revisa los valores del extracto: el total no puede ser menor que el mínimo y el pago vence después del corte.",
    "invalid_tax" to "Escribe cómo se llama el impuesto y un porcentaje entre 0 y 100.",
    "invalid_recurrence" to "Revisa cada cuánto se repite y hasta cuándo.",
    "missing_file" to "Falta el archivo.",
    "missing_separator" to "Elige el separador de columnas.",
    "missing_target" to "Elige la cuenta de destino.",
    "missing_target_amount" to "Las cuentas tienen monedas distintas. Escribe cuánto llegó al destino.",
    "name_length" to "El nombre debe tener entre 1 y 60 caracteres.",
    "no_session" to "Inicia sesión para continuar.",
    "not_a_card" to "Esa cuenta no es una tarjeta de crédito.",
    "not_actual_export" to "El archivo no es una exportación de Actual Budget.",
    "not_csv" to "El archivo no tiene forma de CSV.",
    "occurrence_not_found" to "Esa fecha ya no está pendiente en este programado.",
    "occurrence_resolved" to "Esa fecha ya tenía otra respuesta. Revisa la versión actual.",
    "only_last_four_digits" to "De la tarjeta solo se guardan los últimos 4 dígitos.",
    "opening_cannot_convert" to "Un saldo inicial no puede cambiar de tipo ni de cuenta.",
    "opening_needs_account" to "El saldo inicial se define al crear la cuenta.",
    "other_site" to "La solicitud viene de otro sitio.",
    "password_already_set" to "La contraseña ya está configurada.",
    "password_not_set" to "Primero configura la contraseña.",
    "payment_date_out_of_range" to "Elige un día entre hoy y el próximo corte.",
    "plugin_asks_for_more" to "Ese plugin pide más de lo que Keel permite.",
    "plugin_changed" to "El archivo no es el que se revisó, así que no se instaló. Intenta más tarde.",
    "plugin_damaged" to "Ese archivo no es un plugin de Keel o está dañado.",
    "plugin_key_missing" to "A ese plugin le falta su clave. La escribe quien administra este Keel, en Plugins.",
    "plugin_key_rejected" to "El sitio no aceptó la clave del plugin. Revísala en Plugins.",
    "plugin_list_unavailable" to "No se pudo leer la lista oficial de plugins. Revisa la conexión del servidor.",
    "plugin_needs_update" to "Ese plugin necesita un Keel más nuevo. Actualiza Keel e intenta de nuevo.",
    "plugin_not_found" to "Ese plugin ya no está.",
    "plugin_reads_nothing" to "Ese archivo no es de un banco ni de inversiones.",
    "companion_expected" to "Ese archivo no es una mascota.",
    "companion_not_found" to "Esa mascota ya no está.",
    "plugin_product_taken" to "Ya hay un plugin que lee esos extractos. Quítalo antes de instalar este.",
    "price_date_taken" to "Ya hay fechas registradas después de ese día. Elige una posterior.",
    "purchase_not_found" to "Esa compra no existe o fue eliminada.",
    "quote_not_found" to "Esa fuente no tiene un precio reciente para ese código. Revísalo.",
    "route_not_found" to "Esa ruta no existe.",
    "same_account" to "La cuenta de origen y la de destino deben ser distintas.",
    "schedule_changed" to "El programado cambió desde otro dispositivo. Revisa la versión actual.",
    "schedule_currency" to "Las cuentas de un programado deben tener la misma moneda.",
    "schedule_has_history" to "Ya tiene movimientos registrados. Cancélalo para conservarlos.",
    "schedule_not_found" to "Ese programado no existe.",
    "schedule_start" to "La próxima fecha debe ser desde hoy y posterior a la última registrada.",
    "separator_not_supported" to "Ese separador de columnas no se admite.",
    "split_not_allowed" to "Solo un gasto o un ingreso se divide, en dos o más partes.",
    "splits_mismatch" to "Las partes deben sumar el monto total.",
    "statement_imported" to "Ese corte viene de un extracto importado. Para quitarlo, deshaz la importación.",
    "statement_not_found" to "Ese corte no existe.",
    "system_category" to "Esta categoría la usa el sistema y no se edita.",
    "tag_too_long" to "Una etiqueta admite hasta 40 caracteres.",
    "target_not_allowed" to "Solo una transferencia lleva cuenta de destino.",
    "text_too_long" to "La descripción o la nota son demasiado largas.",
    "too_many_files" to "Un movimiento admite hasta 10 adjuntos.",
    "too_many_tags" to "Un movimiento admite hasta 20 etiquetas.",
    "transaction_already_saved" to "Este movimiento ya se había guardado con otros datos. Búscalo en la lista para corregirlo.",
    "transaction_changed" to "El movimiento cambió desde otro dispositivo. Revisa la versión actual.",
    "transaction_does_not_match" to "Ese movimiento es de otra cuenta o de otro tipo.",
    "transaction_linked" to "Ese movimiento ya corresponde a otra fecha programada.",
    "transaction_not_found" to "Ese movimiento no existe o fue eliminado.",
    "upload_failed" to "El archivo no llegó completo o es demasiado grande.",
    "wrong_password" to "La contraseña no es correcta.",
    "wrong_setup_code" to "El código no es correcto o ya venció.",
    "zero_adjustment" to "Un ajuste no puede ser de cero.",
    "zero_split" to "Cada parte necesita un monto.",
)
