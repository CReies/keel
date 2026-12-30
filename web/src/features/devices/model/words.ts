import { tr } from "../../../shared/language/tr.ts";

/** As short as `keel-vault` accepts it, without counting repeated spaces. */
export const SHORTEST = 12;
export const isLongEnough = (phrase: string) => phrase.trim().replaceAll(/\s+/g, " ").length >= SHORTEST;

/** What each way of failing means for the person. */
export function reason(e: Error): string {
  switch (e.message) {
    case "closed": return tr("Cerraste la ventana de Google antes de terminar.");
    case "denied": return tr("Falta el permiso. Vuelve a entrar y marca la casilla de Google Drive.");
    case "blocked": return tr("El navegador bloqueó la ventana de Google. Permite las ventanas emergentes de Keel e intenta de nuevo.");
    case "offline": return tr("No hay conexión con Google. Intenta de nuevo en un momento.");
    case "busy": return tr("Google Drive está ocupado. Intenta de nuevo en un momento.");
    case "full": return tr("Tu Google Drive está lleno. Libera espacio e intenta de nuevo.");
    case "wrong": return tr("No abre con eso. Revisa cómo lo escribiste.");
    case "short": return tr("Usa al menos {count} caracteres.", { count: SHORTEST });
    case "newer": return tr("Otro dispositivo usa una versión más nueva de Keel. Actualiza este.");
    case "damaged": return tr("Lo que hay en Google Drive está dañado. No cambió nada aquí.");
    default: return tr("No se pudo. Intenta de nuevo.");
  }
}
