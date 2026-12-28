import type { ErrorCode } from "../../api/types/ErrorCode";
import { shortDate } from "./dates.ts";

type PlainCode = Exclude<ErrorCode["code"], "password_too_short" | "too_many_attempts" | "category_mismatch" | "account_without_transactions" | "money_already_recorded" | "not_enough_units" | "goal_over_assigned" | "loan_money_recorded" | "plugin_new_sites" | "quote_currency" | "too_many_companions">;

const TEXTS: Record<PlainCode, string> = {
  admin_only: "Solo quien administra este Keel puede hacer eso.",
  other_user: "En este dispositivo entró otra persona. Recarga la página.",
  user_inactive: "Tu usuario está desactivado. Habla con quien administra este Keel.",
  user_name_taken: "Ya hay un usuario con ese nombre.",
  user_not_found: "Ese usuario no existe.",
  account_archived: "La cuenta está archivada. Reactívala para usarla.",
  account_changed: "La cuenta cambió desde otro dispositivo. Revisa la versión actual.",
  account_has_balance: "La cuenta todavía tiene saldo. Transfiérelo o ajústalo antes de archivarla.",
  account_has_investments: "La cuenta tiene CDT o inversiones: debe seguir siendo de inversión.",
  asset_has_operations: "Primero elimina sus compras, ventas y dividendos.",
  asset_name_taken: "Ya hay una inversión con ese nombre en la cuenta.",
  asset_not_found: "Esa inversión no existe.",
  cdt_closed: "Ese CDT ya terminó. Deshaz el cierre para cambiarlo.",
  cdt_has_payments: "Con esos datos no cuadran los intereses que ya registraste.",
  cdt_not_found: "Ese CDT no existe.",
  cdt_payment_not_pending: "Ese pago de intereses no está pendiente.",
  cdt_payments_pending: "Primero registra los intereses pendientes.",
  cdt_renewed: "Ese CDT se renovó. Elimina primero el nuevo.",
  future_investment: "La fecha no puede ser futura.",
  invalid_cdt_terms: "Revisa el capital, la tasa y las fechas del CDT.",
  invalid_operation: "Revisa las unidades, el monto y la comisión.",
  invalid_price: "Escribe un precio mayor que cero.",
  investment_changed: "Esto cambió desde otro dispositivo. Revisa la versión actual.",
  not_an_investment: "Elige una cuenta de tipo inversión.",
  prices_unavailable: "La fuente de precios no responde. Puedes escribir el precio a mano.",
  budget_exceeds_parent: "Las subcategorías no pueden sumar más que el presupuesto de su categoría principal.",
  emergency_fund_exists: "Ya tienes un fondo de emergencia en esa moneda.",
  goal_changed: "El objetivo cambió desde otro dispositivo. Revisa la versión actual.",
  goal_closed: "Ese objetivo ya terminó. Vuelve a abrirlo para cambiarlo.",
  goal_not_found: "Ese objetivo no existe.",
  invalid_goal: "Revisa la meta del objetivo y dónde está su dinero.",
  future_date: "La fecha no puede ser futura.",
  invalid_loan: "La fecha límite no puede ser anterior al préstamo.",
  loan_changed: "El préstamo cambió desde otro dispositivo. Revisa la versión actual.",
  loan_currency: "Esa cuenta tiene otra moneda.",
  loan_has_movements: "El préstamo ya tiene abonos o cuotas programadas. Quítalos primero, o archívalo cuando quede en cero.",
  loan_not_found: "Ese préstamo no existe.",
  loan_overpaid: "Es más de lo que falta. Si parte fue interés, escríbelo aparte.",
  loan_pending: "Todavía falta dinero por pagar en ese préstamo.",
  account_name_taken: "Ya hay una cuenta con ese nombre.",
  account_not_found: "Esa cuenta no existe.",
  actual_too_large: "La base de Actual es demasiado grande.",
  too_many_rows: "El archivo tiene demasiadas filas. Pártelo en varios.",
  amount_not_positive: "Escribe un monto mayor que cero.",
  amount_too_large: "El monto supera el máximo permitido.",
  amounts_mismatch: "En la misma moneda, lo que sale debe ser igual a lo que llega.",
  assistant_busy: "El Banker todavía está respondiendo. Espera a que termine.",
  assistant_interrupted: "Keel se reinició antes de responder.",
  assistant_key_rejected: "El proveedor no aceptó la clave. Revísala en los ajustes del Banker.",
  assistant_limit: "Llegaste al tope del mes.",
  assistant_model_not_found: "El proveedor no encuentra ese modelo. Revisa su nombre en los ajustes del Banker.",
  assistant_no_credit: "La cuenta de tu proveedor no tiene saldo disponible.",
  assistant_no_photos: "El modelo elegido no entiende fotos. Escríbelo o cambia el modelo en los ajustes del Banker.",
  assistant_no_voice: "Las notas de voz no están disponibles con lo que configuraste. Actívalas en los ajustes del Banker.",
  assistant_not_accepted: "Hace falta tu permiso para enviar los mensajes al proveedor.",
  assistant_off: "El Banker no está configurado.",
  assistant_refused: "El modelo no quiso responder ese mensaje. Prueba a decirlo de otra forma.",
  assistant_unavailable: "El proveedor del Banker no respondió. Intenta de nuevo en un momento.",
  conversation_not_found: "Esa conversación ya no existe.",
  file_not_found: "Ese archivo ya no existe.",
  file_too_large: "El archivo pesa más de 10 MB.",
  too_many_files: "Un movimiento admite hasta 10 adjuntos.",
  file_not_supported: "Ese archivo no es una foto o un audio que Keel pueda leer.",
  nothing_heard: "No se entendió nada en el audio. Grábalo de nuevo.",
  discord_off: "Todavía no hay un bot de Discord.",
  telegram_off: "Todavía no hay un bot de Telegram.",
  discord_token_rejected: "Discord no aceptó ese token. Cópialo de nuevo.",
  telegram_token_rejected: "Telegram no aceptó ese token. Cópialo de nuevo.",
  discord_unavailable: "Discord no respondió. Intenta de nuevo en un momento.",
  telegram_unavailable: "Telegram no respondió. Intenta de nuevo en un momento.",
  proposal_closed: "Esa propuesta ya se resolvió.",
  proposal_expired: "Esa propuesta venció. Vuelve a pedirla.",
  plugin_asks_for_more: "Ese plugin pide más de lo que Keel permite.",
  plugin_changed: "El archivo no es el que se revisó, así que no se instaló. Intenta más tarde.",
  plugin_damaged: "Ese archivo no es un plugin de Keel o está dañado.",
  plugin_key_missing: "A ese plugin le falta su clave. La escribe quien administra este Keel, en Plugins.",
  plugin_key_rejected: "El sitio no aceptó la clave del plugin. Revísala en Plugins.",
  plugin_list_unavailable: "No se pudo leer la lista oficial de plugins. Revisa la conexión del servidor.",
  plugin_needs_update: "Ese plugin necesita un Keel más nuevo. Actualiza Keel e intenta de nuevo.",
  plugin_not_found: "Ese plugin ya no está.",
  plugin_reads_nothing: "Ese archivo no es de un banco ni de inversiones.",
  companion_expected: "Ese archivo no es una mascota.",
  companion_not_found: "Esa mascota ya no está.",
  plugin_product_taken: "Ya hay un plugin que lee esos extractos. Quítalo antes de instalar este.",
  quote_not_found: "Esa fuente no tiene un precio reciente para ese código. Revísalo.",
  proposal_not_found: "Esa propuesta ya no existe.",
  provider_not_allowed: "Esa dirección no está entre los proveedores permitidos.",
  service_not_local: "Solo se admiten direcciones de tu propia red, como http://192.168.1.5:11434.",
  voice_key_missing: "La voz usa otro servicio: escribe también su clave.",
  backup_not_found: "Esa copia no existe.",
  batch_size: "Selecciona entre 1 y 500 movimientos.",
  card_not_configured: "Primero configura el cupo y el corte de la tarjeta.",
  card_payment_scheduled: "El pago de la tarjeta ya sale solo en el calendario, con lo que toque cada mes.",
  category_has_children: "Esa categoría tiene subcategorías. Muévelas antes de ponerla dentro de otra.",
  category_name_taken: "Ya hay una categoría con ese nombre.",
  category_not_allowed: "Solo los ingresos y los gastos llevan categoría.",
  category_not_found: "Esa categoría no existe.",
  csv_columns_not_found: "No se reconocen columnas de fecha y monto en este archivo.",
  date_out_of_range: "La fecha debe estar entre 1990 y 2100.",
  difference_remains: "Todavía hay una diferencia. Resuélvela o ajústala.",
  future_closing: "No se puede cerrar una fecha futura.",
  future_statement: "Ese corte todavía no ha llegado.",
  import_not_found: "Esa importación no existe o ya se deshizo.",
  internal: "Ocurrió un error en el servidor. Revisa sus registros.",
  invalid_card_terms: "Revisa el cupo, el corte y el pago de la tarjeta.",
  invalid_data: "Los datos enviados no tienen el formato esperado.",
  invalid_date: "La fecha no es válida.",
  invalid_id: "El identificador no es válido.",
  invalid_installments: "Las cuotas deben estar entre 1 y 120.",
  invalid_page: "La página solicitada no es válida.",
  invalid_parent_category: "Elige una categoría principal del mismo tipo.",
  invalid_tax: "El porcentaje del impuesto debe ser mayor que cero y hasta 100.",
  invalid_statement: "Revisa los valores del extracto: el total no puede ser menor que el mínimo y el pago vence después del corte.",
  invalid_recurrence: "Revisa cada cuánto se repite y hasta cuándo.",
  missing_file: "Falta el archivo.",
  missing_separator: "Elige el separador de columnas.",
  missing_target: "Elige la cuenta de destino.",
  missing_target_amount: "Las cuentas tienen monedas distintas. Escribe cuánto llegó al destino.",
  name_length: "El nombre debe tener entre 1 y 60 caracteres.",
  no_session: "Inicia sesión para continuar.",
  not_a_card: "Esa cuenta no es una tarjeta de crédito.",
  not_actual_export: "El archivo no es una exportación de Actual Budget.",
  not_csv: "El archivo no tiene forma de CSV.",
  occurrence_not_found: "Esa fecha ya no está pendiente en este programado.",
  occurrence_resolved: "Esa fecha ya tenía otra respuesta. Revisa la versión actual.",
  only_last_four_digits: "De la tarjeta solo se guardan los últimos 4 dígitos.",
  opening_cannot_convert: "Un saldo inicial no puede cambiar de tipo ni de cuenta.",
  opening_needs_account: "El saldo inicial se define al crear la cuenta.",
  other_site: "La solicitud viene de otro sitio.",
  password_not_set: "Primero configura la contraseña.",
  payment_date_out_of_range: "Elige un día entre hoy y el próximo corte.",
  price_date_taken: "Ya hay fechas registradas después de ese día. Elige una posterior.",
  purchase_not_found: "Esa compra no existe o fue eliminada.",
  route_not_found: "Esa ruta no existe.",
  same_account: "La cuenta de origen y la de destino deben ser distintas.",
  schedule_changed: "El programado cambió desde otro dispositivo. Revisa la versión actual.",
  schedule_currency: "Las cuentas de un programado deben tener la misma moneda.",
  schedule_has_history: "Ya tiene movimientos registrados. Cancélalo para conservarlos.",
  schedule_not_found: "Ese programado no existe.",
  schedule_start: "La próxima fecha debe ser desde hoy y posterior a la última registrada.",
  separator_not_supported: "Ese separador de columnas no se admite.",
  split_not_allowed: "Solo un gasto o un ingreso se divide, en dos o más partes.",
  splits_mismatch: "Las partes deben sumar el monto total.",
  statement_imported: "Ese corte viene de un extracto importado. Para quitarlo, deshaz la importación.",
  statement_not_found: "Ese corte no existe.",
  system_category: "Esta categoría la usa el sistema y no se edita.",
  tag_too_long: "Una etiqueta admite hasta 40 caracteres.",
  target_not_allowed: "Solo una transferencia lleva cuenta de destino.",
  text_too_long: "La descripción o la nota son demasiado largas.",
  too_many_tags: "Un movimiento admite hasta 20 etiquetas.",
  transaction_already_saved: "Este movimiento ya se había guardado con otros datos. Búscalo en la lista para corregirlo.",
  transaction_changed: "El movimiento cambió desde otro dispositivo. Revisa la versión actual.",
  transaction_does_not_match: "Ese movimiento es de otra cuenta o de otro tipo.",
  transaction_linked: "Ese movimiento ya corresponde a otra fecha programada.",
  transaction_not_found: "Ese movimiento no existe o fue eliminado.",
  upload_failed: "El archivo no llegó completo o es demasiado grande.",
  wrong_password: "El usuario o la contraseña no son correctos.",
  wrong_setup_code: "El código no es correcto o ya venció.",
  zero_adjustment: "Un ajuste no puede ser de cero.",
  zero_split: "Cada parte necesita un monto.",
};

/** The text shown for each code the API answers. */
export function errorText(e: ErrorCode): string {
  switch (e.code) {
    case "password_too_short":
      return `La contraseña debe tener al menos ${e.min} caracteres.`;
    case "too_many_attempts":
      return `Demasiados intentos. Prueba de nuevo en ${e.seconds} segundos.`;
    case "category_mismatch":
      return `La categoría «${e.category}» no corresponde a un ${e.kind === "income" ? "ingreso" : "gasto"}.`;
    case "account_without_transactions":
      return `«${e.name}» no tiene movimientos.`;
    case "money_already_recorded":
      return `En esa cuenta ya hay un movimiento igual del ${shortDate(e.date)}. Ábrelo y conviértelo en transferencia con la cuenta de inversión; aquí elige que el dinero está en la inversión.`;
    case "goal_over_assigned":
      return `«${e.account}» no tiene tanto dinero sin objetivo.`;
    case "loan_money_recorded":
      return `En esa cuenta ya hay un movimiento igual del ${shortDate(e.date)}. Si es el mismo, elige que ya está en tus movimientos.`;
    case "plugin_new_sites":
      return `Ese plugin ahora pregunta a ${e.sites.join(" y ")}, que no has aceptado. Ciérralo y ábrelo otra vez para revisarlo.`;
    case "quote_currency":
      return `Ese precio está en ${e.currency} y la cuenta, en otra moneda.`;
    case "too_many_companions":
      return `Puedes tener hasta ${e.max} mascotas tuyas. Quita una antes de agregar otra.`;
    case "not_enough_units":
      return `No alcanzan las unidades que tenías el ${shortDate(e.date)}.`;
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
  e instanceof ApiError ? e.message : "Algo falló en la aplicación. Recarga la página.";
