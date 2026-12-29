import type { ErrorCode } from "../../api/types/shared/ErrorCode";
import { shortDate } from "./dates.ts";
import { listed } from "../language/listed.ts";
import { tr } from "../language/tr.ts";

type PlainCode = Exclude<ErrorCode["code"], "password_too_short" | "too_many_attempts" | "category_mismatch" | "account_without_transactions" | "money_already_recorded" | "not_enough_units" | "goal_over_assigned" | "loan_money_recorded" | "plugin_new_sites" | "quote_currency" | "too_many_companions">;

const TEXTS: Record<PlainCode, string> = {
  admin_only: tr("Solo quien administra este Keel puede hacer eso."),
  other_user: tr("En este dispositivo entró otra persona. Recarga la página."),
  user_inactive: tr("Tu usuario está desactivado. Habla con quien administra este Keel."),
  user_name_taken: tr("Ya hay un usuario con ese nombre."),
  user_not_found: tr("Ese usuario no existe."),
  account_archived: tr("La cuenta está archivada. Reactívala para usarla."),
  account_changed: tr("La cuenta cambió desde otro dispositivo. Revisa la versión actual."),
  account_has_balance: tr("La cuenta todavía tiene saldo. Transfiérelo o ajústalo antes de archivarla."),
  account_has_investments: tr("La cuenta tiene CDT o inversiones: debe seguir siendo de inversión."),
  asset_has_operations: tr("Primero elimina sus compras, ventas y dividendos."),
  asset_name_taken: tr("Ya hay una inversión con ese nombre en la cuenta."),
  asset_not_found: tr("Esa inversión no existe."),
  cdt_closed: tr("Ese CDT ya terminó. Deshaz el cierre para cambiarlo."),
  cdt_has_payments: tr("Con esos datos no cuadran los intereses que ya registraste."),
  cdt_not_found: tr("Ese CDT no existe."),
  cdt_payment_not_pending: tr("Ese pago de intereses no está pendiente."),
  cdt_payments_pending: tr("Primero registra los intereses pendientes."),
  cdt_renewed: tr("Ese CDT se renovó. Elimina primero el nuevo."),
  future_investment: tr("La fecha no puede ser futura."),
  invalid_cdt_terms: tr("Revisa el capital, la tasa y las fechas del CDT."),
  invalid_operation: tr("Revisa las unidades, el monto y la comisión."),
  invalid_price: tr("Escribe un precio mayor que cero."),
  investment_changed: tr("Esto cambió desde otro dispositivo. Revisa la versión actual."),
  not_an_investment: tr("Elige una cuenta de tipo inversión."),
  prices_unavailable: tr("La fuente de precios no responde. Puedes escribir el precio a mano."),
  budget_exceeds_parent: tr("Las subcategorías no pueden sumar más que el presupuesto de su categoría principal."),
  emergency_fund_exists: tr("Ya tienes un fondo de emergencia en esa moneda."),
  goal_changed: tr("El objetivo cambió desde otro dispositivo. Revisa la versión actual."),
  goal_closed: tr("Ese objetivo ya terminó. Vuelve a abrirlo para cambiarlo."),
  goal_not_found: tr("Ese objetivo no existe."),
  invalid_goal: tr("Revisa la meta del objetivo y dónde está su dinero."),
  future_date: tr("La fecha no puede ser futura."),
  invalid_loan: tr("La fecha límite no puede ser anterior al préstamo."),
  loan_changed: tr("El préstamo cambió desde otro dispositivo. Revisa la versión actual."),
  loan_currency: tr("Esa cuenta tiene otra moneda."),
  loan_has_movements: tr("El préstamo ya tiene abonos o cuotas programadas. Quítalos primero, o archívalo cuando quede en cero."),
  loan_not_found: tr("Ese préstamo no existe."),
  loan_overpaid: tr("Es más de lo que falta. Si parte fue interés, escríbelo aparte."),
  loan_pending: tr("Todavía falta dinero por pagar en ese préstamo."),
  account_name_taken: tr("Ya hay una cuenta con ese nombre."),
  account_not_found: tr("Esa cuenta no existe."),
  actual_too_large: tr("La base de Actual es demasiado grande."),
  too_many_rows: tr("El archivo tiene demasiadas filas. Pártelo en varios."),
  amount_not_positive: tr("Escribe un monto mayor que cero."),
  amount_too_large: tr("El monto supera el máximo permitido."),
  amounts_mismatch: tr("En la misma moneda, lo que sale debe ser igual a lo que llega."),
  assistant_busy: tr("El Banker todavía está respondiendo. Espera a que termine."),
  assistant_interrupted: tr("Keel se reinició antes de responder."),
  assistant_key_rejected: tr("El proveedor no aceptó la clave. Revísala en los ajustes del Banker."),
  assistant_limit: tr("Llegaste al tope del mes."),
  assistant_model_not_found: tr("El proveedor no encuentra ese modelo. Revisa su nombre en los ajustes del Banker."),
  assistant_no_credit: tr("La cuenta de tu proveedor no tiene saldo disponible."),
  assistant_no_photos: tr("El modelo elegido no entiende fotos. Escríbelo o cambia el modelo en los ajustes del Banker."),
  assistant_no_voice: tr("Las notas de voz no están disponibles con lo que configuraste. Actívalas en los ajustes del Banker."),
  assistant_not_accepted: tr("Hace falta tu permiso para enviar los mensajes al proveedor."),
  assistant_off: tr("El Banker no está configurado."),
  assistant_refused: tr("El modelo no quiso responder ese mensaje. Prueba a decirlo de otra forma."),
  assistant_unavailable: tr("El proveedor del Banker no respondió. Intenta de nuevo en un momento."),
  conversation_not_found: tr("Esa conversación ya no existe."),
  file_not_found: tr("Ese archivo ya no existe."),
  file_too_large: tr("El archivo pesa más de 10 MB."),
  too_many_files: tr("Un movimiento admite hasta 10 adjuntos."),
  file_not_supported: tr("Ese archivo no es una foto o un audio que Keel pueda leer."),
  nothing_heard: tr("No se entendió nada en el audio. Grábalo de nuevo."),
  discord_off: tr("Todavía no hay un bot de Discord."),
  telegram_off: tr("Todavía no hay un bot de Telegram."),
  discord_token_rejected: tr("Discord no aceptó ese token. Cópialo de nuevo."),
  telegram_token_rejected: tr("Telegram no aceptó ese token. Cópialo de nuevo."),
  discord_unavailable: tr("Discord no respondió. Intenta de nuevo en un momento."),
  telegram_unavailable: tr("Telegram no respondió. Intenta de nuevo en un momento."),
  proposal_closed: tr("Esa propuesta ya se resolvió."),
  proposal_expired: tr("Esa propuesta venció. Vuelve a pedirla."),
  plugin_asks_for_more: tr("Ese plugin pide más de lo que Keel permite."),
  plugin_changed: tr("El archivo no es el que se revisó, así que no se instaló. Intenta más tarde."),
  plugin_damaged: tr("Ese archivo no es un plugin de Keel o está dañado."),
  plugin_key_missing: tr("A ese plugin le falta su clave. La escribe quien administra este Keel, en Plugins."),
  plugin_key_rejected: tr("El sitio no aceptó la clave del plugin. Revísala en Plugins."),
  plugin_list_unavailable: tr("No se pudo leer la lista oficial de plugins. Revisa la conexión del servidor."),
  plugin_needs_update: tr("Ese plugin necesita un Keel más nuevo. Actualiza Keel e intenta de nuevo."),
  plugin_not_found: tr("Ese plugin ya no está."),
  plugin_reads_nothing: tr("Ese archivo no es de un banco ni de inversiones."),
  companion_expected: tr("Ese archivo no es una mascota."),
  companion_not_found: tr("Esa mascota ya no está."),
  plugin_product_taken: tr("Ya hay un plugin que lee esos extractos. Quítalo antes de instalar este."),
  quote_not_found: tr("Esa fuente no tiene un precio reciente para ese código. Revísalo."),
  proposal_not_found: tr("Esa propuesta ya no existe."),
  provider_not_allowed: tr("Esa dirección no está entre los proveedores permitidos."),
  service_not_local: tr("Solo se admiten direcciones de tu propia red, como http://192.168.1.5:11434."),
  voice_key_missing: tr("La voz usa otro servicio: escribe también su clave."),
  backup_not_found: tr("Esa copia no existe."),
  batch_size: tr("Selecciona entre 1 y 500 movimientos."),
  card_not_configured: tr("Primero configura el cupo y el corte de la tarjeta."),
  card_payment_scheduled: tr("El pago de la tarjeta ya sale solo en el calendario, con lo que toque cada mes."),
  category_has_children: tr("Esa categoría tiene subcategorías. Muévelas antes de ponerla dentro de otra."),
  category_name_taken: tr("Ya hay una categoría con ese nombre."),
  category_not_allowed: tr("Solo los ingresos y los gastos llevan categoría."),
  category_not_found: tr("Esa categoría no existe."),
  csv_columns_not_found: tr("No se reconocen columnas de fecha y monto en este archivo."),
  date_out_of_range: tr("La fecha debe estar entre 1990 y 2100."),
  difference_remains: tr("Todavía hay una diferencia. Resuélvela o ajústala."),
  future_closing: tr("No se puede cerrar una fecha futura."),
  future_statement: tr("Ese corte todavía no ha llegado."),
  import_not_found: tr("Esa importación no existe o ya se deshizo."),
  internal: tr("Ocurrió un error en el servidor. Revisa sus registros."),
  invalid_card_terms: tr("Revisa el cupo, el corte y el pago de la tarjeta."),
  invalid_data: tr("Los datos enviados no tienen el formato esperado."),
  invalid_date: tr("La fecha no es válida."),
  invalid_id: tr("El identificador no es válido."),
  invalid_installments: tr("Las cuotas deben estar entre 1 y 120."),
  invalid_page: tr("La página solicitada no es válida."),
  invalid_parent_category: tr("Elige una categoría principal del mismo tipo."),
  invalid_tax: tr("El porcentaje del impuesto debe ser mayor que cero y hasta 100."),
  invalid_statement: tr("Revisa los valores del extracto: el total no puede ser menor que el mínimo y el pago vence después del corte."),
  invalid_recurrence: tr("Revisa cada cuánto se repite y hasta cuándo."),
  missing_file: tr("Falta el archivo."),
  missing_separator: tr("Elige el separador de columnas."),
  missing_target: tr("Elige la cuenta de destino."),
  missing_target_amount: tr("Las cuentas tienen monedas distintas. Escribe cuánto llegó al destino."),
  name_length: tr("El nombre debe tener entre 1 y 60 caracteres."),
  no_session: tr("Inicia sesión para continuar."),
  not_a_card: tr("Esa cuenta no es una tarjeta de crédito."),
  not_actual_export: tr("El archivo no es una exportación de Actual Budget."),
  not_csv: tr("El archivo no tiene forma de CSV."),
  occurrence_not_found: tr("Esa fecha ya no está pendiente en este programado."),
  occurrence_resolved: tr("Esa fecha ya tenía otra respuesta. Revisa la versión actual."),
  only_last_four_digits: tr("De la tarjeta solo se guardan los últimos 4 dígitos."),
  opening_cannot_convert: tr("Un saldo inicial no puede cambiar de tipo ni de cuenta."),
  opening_needs_account: tr("El saldo inicial se define al crear la cuenta."),
  other_site: tr("La solicitud viene de otro sitio."),
  password_not_set: tr("Primero configura la contraseña."),
  payment_date_out_of_range: tr("Elige un día entre hoy y el próximo corte."),
  price_date_taken: tr("Ya hay fechas registradas después de ese día. Elige una posterior."),
  purchase_not_found: tr("Esa compra no existe o fue eliminada."),
  route_not_found: tr("Esa ruta no existe."),
  same_account: tr("La cuenta de origen y la de destino deben ser distintas."),
  schedule_changed: tr("El programado cambió desde otro dispositivo. Revisa la versión actual."),
  schedule_currency: tr("Las cuentas de un programado deben tener la misma moneda."),
  schedule_has_history: tr("Ya tiene movimientos registrados. Cancélalo para conservarlos."),
  schedule_not_found: tr("Ese programado no existe."),
  schedule_start: tr("La próxima fecha debe ser desde hoy y posterior a la última registrada."),
  separator_not_supported: tr("Ese separador de columnas no se admite."),
  split_not_allowed: tr("Solo un gasto o un ingreso se divide, en dos o más partes."),
  splits_mismatch: tr("Las partes deben sumar el monto total."),
  statement_imported: tr("Ese corte viene de un extracto importado. Para quitarlo, deshaz la importación."),
  statement_not_found: tr("Ese corte no existe."),
  system_category: tr("Esta categoría la usa el sistema y no se edita."),
  tag_too_long: tr("Una etiqueta admite hasta 40 caracteres."),
  target_not_allowed: tr("Solo una transferencia lleva cuenta de destino."),
  text_too_long: tr("La descripción o la nota son demasiado largas."),
  too_many_tags: tr("Un movimiento admite hasta 20 etiquetas."),
  transaction_already_saved: tr("Este movimiento ya se había guardado con otros datos. Búscalo en la lista para corregirlo."),
  transaction_changed: tr("El movimiento cambió desde otro dispositivo. Revisa la versión actual."),
  transaction_does_not_match: tr("Ese movimiento es de otra cuenta o de otro tipo."),
  transaction_linked: tr("Ese movimiento ya corresponde a otra fecha programada."),
  transaction_not_found: tr("Ese movimiento no existe o fue eliminado."),
  upload_failed: tr("El archivo no llegó completo o es demasiado grande."),
  wrong_password: tr("El usuario o la contraseña no son correctos."),
  wrong_setup_code: tr("El código no es correcto o ya venció."),
  zero_adjustment: tr("Un ajuste no puede ser de cero."),
  zero_split: tr("Cada parte necesita un monto."),
};

/** The text shown for each code the API answers. */
export function errorText(e: ErrorCode): string {
  switch (e.code) {
    case "password_too_short":
      return tr("La contraseña debe tener al menos {min} caracteres.", { min: e.min });
    case "too_many_attempts":
      return tr("Demasiados intentos. Prueba de nuevo en {seconds} segundos.", { seconds: e.seconds });
    case "category_mismatch":
      return e.kind === "income" ? tr("La categoría «{category}» no corresponde a un ingreso.", { category: e.category }) : tr("La categoría «{category}» no corresponde a un gasto.", { category: e.category });
    case "account_without_transactions":
      return tr("«{name}» no tiene movimientos.", { name: e.name });
    case "money_already_recorded":
      return tr("En esa cuenta ya hay un movimiento igual del {date}. Ábrelo y conviértelo en transferencia con la cuenta de inversión; aquí elige que el dinero está en la inversión.", { date: shortDate(e.date) });
    case "goal_over_assigned":
      return tr("«{account}» no tiene tanto dinero sin objetivo.", { account: e.account });
    case "loan_money_recorded":
      return tr("En esa cuenta ya hay un movimiento igual del {date}. Si es el mismo, elige que ya está en tus movimientos.", { date: shortDate(e.date) });
    case "plugin_new_sites":
      return tr("Ese plugin ahora pregunta a {places}, que no has aceptado. Ciérralo y ábrelo otra vez para revisarlo.", { places: listed(e.sites) });
    case "quote_currency":
      return tr("Ese precio está en {currency} y la cuenta, en otra moneda.", { currency: e.currency });
    case "too_many_companions":
      return tr("Puedes tener hasta {max} mascotas tuyas. Quita una antes de agregar otra.", { max: e.max });
    case "not_enough_units":
      return tr("No alcanzan las unidades que tenías el {date}.", { date: shortDate(e.date) });
    default:
      return TEXTS[e.code];
  }
}

export class ApiError extends Error {
  constructor(
    readonly code: ErrorCode["code"] | "offline",
    message: string,
    /** What Keel answered, if it did. */
    readonly detail?: ErrorCode,
  ) {
    super(message);
  }
}

export const messageOf = (e: unknown) =>
  e instanceof ApiError ? e.message : tr("Algo falló en la aplicación. Recarga la página.");
