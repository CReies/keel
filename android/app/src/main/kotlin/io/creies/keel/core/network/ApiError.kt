package io.creies.keel.core.network

import io.creies.keel.core.format.listed
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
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

fun messageOf(e: Throwable): String = (e as? ApiError)?.message ?: tr("Algo falló en la aplicación. Intenta de nuevo.")

/** The text shown for each code the API answers. The same ones as the web. */
fun errorText(e: ErrorDetail): String = when (e.code) {
    "password_too_short" -> tr("La contraseña debe tener al menos {min} caracteres.", "min" to e.min)
    "too_many_attempts" -> tr("Demasiados intentos. Prueba de nuevo en {seconds} segundos.", "seconds" to e.seconds)
    "category_mismatch" -> if (e.kind == TransactionKind.Income) tr("La categoría «{category}» no corresponde a un ingreso.", "category" to e.category) else tr("La categoría «{category}» no corresponde a un gasto.", "category" to e.category)
    "account_without_transactions" -> tr("«{name}» no tiene movimientos.", "name" to e.name)
    "money_already_recorded" -> tr("En esa cuenta ya hay un movimiento igual del {date}. Ábrelo y conviértelo en transferencia con la cuenta de inversión; aquí elige que el dinero está en la inversión.", "date" to date(e))
    "goal_over_assigned" -> tr("«{account}» no tiene tanto dinero sin objetivo.", "account" to e.account)
    "loan_money_recorded" -> tr("En esa cuenta ya hay un movimiento igual del {date}. Si es el mismo, elige que ya está en tus movimientos.", "date" to date(e))
    RECORDED_OTHERWISE -> tr("{name} del {value} ya estaba registrado por {account}. Si el monto es otro, corrígelo en ese movimiento.", "name" to e.name, "value" to date(e), "account" to e.account)
    SIMILAR -> tr("Ya hay un movimiento parecido del {value}. Revisa si es el mismo.", "value" to date(e))
    "plugin_new_sites" -> tr("Ese plugin ahora pregunta a {places}, que no has aceptado. Ciérralo y ábrelo otra vez para revisarlo.", "places" to e.sites.listed())
    "too_many_companions" -> tr("Puedes tener hasta {max} mascotas tuyas. Quita una antes de agregar otra.", "max" to e.max)
    "quote_currency" -> tr("Ese precio está en {currency} y la cuenta, en otra moneda.", "currency" to e.currency)
    "not_enough_units" -> tr("No alcanzan las unidades que tenías el {date}.", "date" to date(e))
    else -> TEXTS[e.code] ?: tr("El servidor no respondió bien. Intenta de nuevo.")
}

private fun date(e: ErrorDetail) = e.date?.let(::shortDate).orEmpty()

private val TEXTS = mapOf(
    "admin_only" to tr("Solo quien administra este Keel puede hacer eso."),
    "other_user" to tr("En este celular entró otra persona. Entra de nuevo."),
    "user_inactive" to tr("Tu usuario está desactivado. Habla con quien administra este Keel."),
    "user_name_taken" to tr("Ya hay un usuario con ese nombre."),
    "user_not_found" to tr("Ese usuario no existe."),
    "account_archived" to tr("La cuenta está archivada. Reactívala para usarla."),
    "account_changed" to tr("La cuenta cambió desde otro dispositivo. Revisa la versión actual."),
    "account_has_balance" to tr("La cuenta todavía tiene saldo. Transfiérelo o ajústalo antes de archivarla."),
    "account_has_investments" to tr("La cuenta tiene CDT o inversiones: debe seguir siendo de inversión."),
    "asset_has_operations" to tr("Primero elimina sus compras, ventas y dividendos."),
    "asset_name_taken" to tr("Ya hay una inversión con ese nombre en la cuenta."),
    "asset_not_found" to tr("Esa inversión no existe."),
    "cdt_closed" to tr("Ese CDT ya terminó. Deshaz el cierre para cambiarlo."),
    "cdt_has_payments" to tr("Con esos datos no cuadran los intereses que ya registraste."),
    "cdt_not_found" to tr("Ese CDT no existe."),
    "cdt_payment_not_pending" to tr("Ese pago de intereses no está pendiente."),
    "cdt_payments_pending" to tr("Primero registra los intereses pendientes."),
    "cdt_renewed" to tr("Ese CDT se renovó. Elimina primero el nuevo."),
    "future_investment" to tr("La fecha no puede ser futura."),
    "invalid_cdt_terms" to tr("Revisa el capital, la tasa y las fechas del CDT."),
    "invalid_operation" to tr("Revisa las unidades, el monto y la comisión."),
    "invalid_price" to tr("Escribe un precio mayor que cero."),
    "investment_changed" to tr("Esto cambió desde otro dispositivo. Revisa la versión actual."),
    "not_an_investment" to tr("Elige una cuenta de tipo inversión."),
    "prices_unavailable" to tr("La fuente de precios no responde. Puedes escribir el precio a mano."),
    "budget_exceeds_parent" to tr("Las subcategorías no pueden sumar más que el presupuesto de su categoría principal."),
    "emergency_fund_exists" to tr("Ya tienes un fondo de emergencia en esa moneda."),
    "goal_changed" to tr("El objetivo cambió desde otro dispositivo. Revisa la versión actual."),
    "goal_closed" to tr("Ese objetivo ya terminó. Vuelve a abrirlo para cambiarlo."),
    "goal_not_found" to tr("Ese objetivo no existe."),
    "invalid_goal" to tr("Revisa la meta del objetivo y dónde está su dinero."),
    "future_date" to tr("La fecha no puede ser futura."),
    "invalid_loan" to tr("La fecha límite no puede ser anterior al préstamo."),
    "loan_changed" to tr("El préstamo cambió desde otro dispositivo. Revisa la versión actual."),
    "loan_currency" to tr("Esa cuenta tiene otra moneda."),
    "loan_has_movements" to tr("El préstamo ya tiene abonos o cuotas programadas. Quítalos primero, o archívalo cuando quede en cero."),
    "loan_not_found" to tr("Ese préstamo no existe."),
    "loan_overpaid" to tr("Es más de lo que falta. Si parte fue interés, escríbelo aparte."),
    "loan_pending" to tr("Todavía falta dinero por pagar en ese préstamo."),
    "account_name_taken" to tr("Ya hay una cuenta con ese nombre."),
    "account_not_found" to tr("Esa cuenta no existe."),
    "actual_too_large" to tr("La base de Actual es demasiado grande."),
    "too_many_rows" to tr("El archivo tiene demasiadas filas. Pártelo en varios."),
    "amount_not_positive" to tr("Escribe un monto mayor que cero."),
    "amount_too_large" to tr("El monto supera el máximo permitido."),
    "amounts_mismatch" to tr("En la misma moneda, lo que sale debe ser igual a lo que llega."),
    "assistant_busy" to tr("El Banker todavía está respondiendo. Espera a que termine."),
    "assistant_interrupted" to tr("Keel se reinició antes de responder."),
    "assistant_key_rejected" to tr("El proveedor no aceptó la clave. Revísala en los ajustes del Banker."),
    "assistant_limit" to tr("Llegaste al tope del mes."),
    "assistant_model_not_found" to tr("El proveedor no encuentra ese modelo. Revisa su nombre en los ajustes del Banker."),
    "assistant_no_credit" to tr("La cuenta de tu proveedor no tiene saldo disponible."),
    "assistant_no_photos" to tr("El modelo elegido no entiende fotos. Escríbelo o cambia el modelo en los ajustes del Banker."),
    "assistant_no_voice" to tr("Las notas de voz no están disponibles con lo que configuraste. Actívalas en los ajustes del Banker."),
    "assistant_not_accepted" to tr("Hace falta tu permiso para enviar los mensajes al proveedor."),
    "assistant_off" to tr("El Banker no está configurado."),
    "assistant_refused" to tr("El modelo no quiso responder ese mensaje. Prueba a decirlo de otra forma."),
    "assistant_unavailable" to tr("El proveedor del Banker no respondió. Intenta de nuevo en un momento."),
    "conversation_not_found" to tr("Esa conversación ya no existe."),
    "file_not_found" to tr("Ese archivo ya no existe."),
    "file_too_large" to tr("El archivo pesa más de 10 MB."),
    "file_not_supported" to tr("Ese archivo no es una foto o un audio que Keel pueda leer."),
    "nothing_heard" to tr("No se entendió nada en el audio. Grábalo de nuevo."),
    "discord_off" to tr("Todavía no hay un bot de Discord."),
    "telegram_off" to tr("Todavía no hay un bot de Telegram."),
    "discord_token_rejected" to tr("Discord no aceptó ese token. Cópialo de nuevo."),
    "telegram_token_rejected" to tr("Telegram no aceptó ese token. Cópialo de nuevo."),
    "discord_unavailable" to tr("Discord no respondió. Intenta de nuevo en un momento."),
    "telegram_unavailable" to tr("Telegram no respondió. Intenta de nuevo en un momento."),
    "proposal_closed" to tr("Esa propuesta ya se resolvió."),
    "proposal_expired" to tr("Esa propuesta venció. Vuelve a pedirla."),
    "proposal_not_found" to tr("Esa propuesta ya no existe."),
    "provider_not_allowed" to tr("Esa dirección no está entre los proveedores permitidos."),
    "service_not_local" to tr("Solo se admiten direcciones de tu propia red, como http://192.168.1.5:11434."),
    "voice_key_missing" to tr("La voz usa otro servicio: escribe también su clave."),
    "backup_not_found" to tr("Esa copia no existe."),
    "batch_size" to tr("Selecciona entre 1 y 500 movimientos."),
    "card_not_configured" to tr("Primero configura el cupo y el corte de la tarjeta."),
    "card_payment_scheduled" to tr("El pago de la tarjeta ya sale solo en el calendario, con lo que toque cada mes."),
    "category_has_children" to tr("Esa categoría tiene subcategorías. Muévelas antes de ponerla dentro de otra."),
    "category_name_taken" to tr("Ya hay una categoría con ese nombre."),
    "category_not_allowed" to tr("Solo los ingresos y los gastos llevan categoría."),
    "category_not_found" to tr("Esa categoría no existe."),
    "csv_columns_not_found" to tr("No se reconocen columnas de fecha y monto en este archivo."),
    "date_out_of_range" to tr("La fecha debe estar entre 1990 y 2100."),
    "difference_remains" to tr("Todavía hay una diferencia. Resuélvela o ajústala."),
    "future_closing" to tr("No se puede cerrar una fecha futura."),
    "future_statement" to tr("Ese corte todavía no ha llegado."),
    "import_not_found" to tr("Esa importación no existe o ya se deshizo."),
    "internal" to tr("Ocurrió un error en el servidor. Revisa sus registros."),
    "invalid_card_terms" to tr("Revisa el cupo, el corte y el pago de la tarjeta."),
    "invalid_data" to tr("Los datos enviados no tienen el formato esperado."),
    "invalid_date" to tr("La fecha no es válida."),
    "invalid_id" to tr("El identificador no es válido."),
    "invalid_installments" to tr("Las cuotas deben estar entre 1 y 120."),
    "invalid_page" to tr("La página solicitada no es válida."),
    "invalid_parent_category" to tr("Elige una categoría principal del mismo tipo."),
    "invalid_statement" to tr("Revisa los valores del extracto: el total no puede ser menor que el mínimo y el pago vence después del corte."),
    "invalid_tax" to tr("Escribe cómo se llama el impuesto y un porcentaje entre 0 y 100."),
    "invalid_recurrence" to tr("Revisa cada cuánto se repite y hasta cuándo."),
    "missing_file" to tr("Falta el archivo."),
    "missing_separator" to tr("Elige el separador de columnas."),
    "missing_target" to tr("Elige la cuenta de destino."),
    "missing_target_amount" to tr("Las cuentas tienen monedas distintas. Escribe cuánto llegó al destino."),
    "name_length" to tr("El nombre debe tener entre 1 y 60 caracteres."),
    "no_session" to tr("Inicia sesión para continuar."),
    "not_a_card" to tr("Esa cuenta no es una tarjeta de crédito."),
    "not_actual_export" to tr("El archivo no es una exportación de Actual Budget."),
    "not_csv" to tr("El archivo no tiene forma de CSV."),
    "occurrence_not_found" to tr("Esa fecha ya no está pendiente en este programado."),
    "occurrence_resolved" to tr("Esa fecha ya tenía otra respuesta. Revisa la versión actual."),
    "only_last_four_digits" to tr("De la tarjeta solo se guardan los últimos 4 dígitos."),
    "opening_cannot_convert" to tr("Un saldo inicial no puede cambiar de tipo ni de cuenta."),
    "opening_needs_account" to tr("El saldo inicial se define al crear la cuenta."),
    "other_site" to tr("La solicitud viene de otro sitio."),
    "password_already_set" to tr("La contraseña ya está configurada."),
    "password_not_set" to tr("Primero configura la contraseña."),
    "payment_date_out_of_range" to tr("Elige un día entre hoy y el próximo corte."),
    "plugin_asks_for_more" to tr("Ese plugin pide más de lo que Keel permite."),
    "plugin_changed" to tr("El archivo no es el que se revisó, así que no se instaló. Intenta más tarde."),
    "plugin_damaged" to tr("Ese archivo no es un plugin de Keel o está dañado."),
    "plugin_key_missing" to tr("A ese plugin le falta su clave. La escribe quien administra este Keel, en Plugins."),
    "plugin_key_rejected" to tr("El sitio no aceptó la clave del plugin. Revísala en Plugins."),
    "plugin_list_unavailable" to tr("No se pudo leer la lista oficial de plugins. Revisa la conexión del servidor."),
    "plugin_needs_update" to tr("Ese plugin necesita un Keel más nuevo. Actualiza Keel e intenta de nuevo."),
    "plugin_not_found" to tr("Ese plugin ya no está."),
    "plugin_reads_nothing" to tr("Ese archivo no es de un banco ni de inversiones."),
    "companion_expected" to tr("Ese archivo no es una mascota."),
    "companion_not_found" to tr("Esa mascota ya no está."),
    "plugin_product_taken" to tr("Ya hay un plugin que lee esos extractos. Quítalo antes de instalar este."),
    "price_date_taken" to tr("Ya hay fechas registradas después de ese día. Elige una posterior."),
    "purchase_not_found" to tr("Esa compra no existe o fue eliminada."),
    "quote_not_found" to tr("Esa fuente no tiene un precio reciente para ese código. Revísalo."),
    "route_not_found" to tr("Esa ruta no existe."),
    "same_account" to tr("La cuenta de origen y la de destino deben ser distintas."),
    "schedule_changed" to tr("El programado cambió desde otro dispositivo. Revisa la versión actual."),
    "schedule_currency" to tr("Las cuentas de un programado deben tener la misma moneda."),
    "schedule_has_history" to tr("Ya tiene movimientos registrados. Cancélalo para conservarlos."),
    "schedule_not_found" to tr("Ese programado no existe."),
    "schedule_start" to tr("La próxima fecha debe ser desde hoy y posterior a la última registrada."),
    "separator_not_supported" to tr("Ese separador de columnas no se admite."),
    "split_not_allowed" to tr("Solo un gasto o un ingreso se divide, en dos o más partes."),
    "splits_mismatch" to tr("Las partes deben sumar el monto total."),
    "statement_imported" to tr("Ese corte viene de un extracto importado. Para quitarlo, deshaz la importación."),
    "statement_not_found" to tr("Ese corte no existe."),
    "system_category" to tr("Esta categoría la usa el sistema y no se edita."),
    "tag_too_long" to tr("Una etiqueta admite hasta 40 caracteres."),
    "target_not_allowed" to tr("Solo una transferencia lleva cuenta de destino."),
    "text_too_long" to tr("La descripción o la nota son demasiado largas."),
    "too_many_files" to tr("Un movimiento admite hasta 10 adjuntos."),
    "too_many_tags" to tr("Un movimiento admite hasta 20 etiquetas."),
    "transaction_already_saved" to tr("Este movimiento ya se había guardado con otros datos. Búscalo en la lista para corregirlo."),
    "transaction_changed" to tr("El movimiento cambió desde otro dispositivo. Revisa la versión actual."),
    "transaction_does_not_match" to tr("Ese movimiento es de otra cuenta o de otro tipo."),
    "transaction_linked" to tr("Ese movimiento ya corresponde a otra fecha programada."),
    "transaction_not_found" to tr("Ese movimiento no existe o fue eliminado."),
    "upload_failed" to tr("El archivo no llegó completo o es demasiado grande."),
    "wrong_password" to tr("La contraseña no es correcta."),
    "wrong_setup_code" to tr("El código no es correcto o ya venció."),
    "zero_adjustment" to tr("Un ajuste no puede ser de cero."),
    "zero_split" to tr("Cada parte necesita un monto."),
)
