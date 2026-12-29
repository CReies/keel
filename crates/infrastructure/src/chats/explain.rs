//! Why something could not be done, for someone who is in a chat.

use crate::error::{ApiError, ErrorCode};
use keel_application::language::Language;

pub fn code_of(e: &ApiError) -> Option<&ErrorCode> {
    match e {
        ApiError::Invalid(c)
        | ApiError::Forbidden(c)
        | ApiError::NotFound(c)
        | ApiError::Conflict(c) => Some(c),
        _ => None,
    }
}

pub fn explain(language: Language, code: Option<&ErrorCode>) -> &'static str {
    let code = code.and_then(|c| serde_json::to_value(c).ok());
    explain_code(language, code.as_ref().and_then(|c| c["code"].as_str()).unwrap_or_default())
}

/// The ones that can happen here. The web has the text of all of them.
pub fn explain_code(language: Language, code: &str) -> &'static str {
    language.say(match code {
        "assistant_busy" => "Todavía estoy respondiendo lo anterior. Dame un momento.",
        "assistant_off" => "Falta configurar tu Banker en Keel, en Ajustes.",
        "assistant_limit" => "Llegaste al tope del mes que pusiste en Keel.",
        "assistant_key_rejected" => {
            "Tu proveedor no aceptó la clave. Revísala en Keel, en los ajustes del Banker."
        }
        "assistant_no_credit" => "La cuenta de tu proveedor no tiene saldo disponible.",
        "assistant_model_not_found" => "Tu proveedor no encuentra el modelo elegido en Keel.",
        "assistant_no_photos" => "El modelo elegido no entiende fotos. Escríbemelo.",
        "assistant_no_voice" => {
            "No puedo escuchar notas de voz con lo que configuraste. Escríbemelo."
        }
        "assistant_refused" => "El modelo no quiso responder eso. Prueba a decirlo de otra forma.",
        "assistant_unavailable" => "Tu proveedor no respondió. Envíamelo de nuevo en un momento.",
        "nothing_heard" => "No entendí nada en el audio. Grábalo de nuevo.",
        "file_not_supported" | "invalid_data" => {
            "Solo entiendo texto, hasta 4 fotos y una nota de voz, de menos de 20 MB."
        }
        "proposal_expired" => "Esa propuesta venció. Vuelve a pedírmela.",
        "proposal_closed" | "proposal_not_found" => "Esa propuesta ya se resolvió.",
        "transaction_changed" => {
            "Ese movimiento cambió en Keel después. Pídeme la corrección de nuevo o hazla en Keel."
        }
        "transaction_not_found" => "Ese movimiento ya no existe en Keel.",
        "amount_not_positive" => "No entendí el monto. Escríbelo como 25.000 o 12,50.",
        "invalid_date" | "date_out_of_range" => "No entendí la fecha. Escríbela como 2026-12-24.",
        "future_date" => "Esa fecha todavía no llega.",
        "same_account" => "Las dos cuentas son la misma.",
        "missing_target_amount" => {
            "Son de distinta moneda: edítalo en Keel para escribir cuánto llegó."
        }
        "text_too_long" => "Es demasiado largo. Envíamelo por partes.",
        "discord_unavailable" | "telegram_unavailable" => {
            "No pude descargar el archivo. Envíalo de nuevo."
        }
        _ => "Algo falló y no guardé nada. Intenta de nuevo o hazlo en Keel.",
    })
}
