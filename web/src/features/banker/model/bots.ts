import type { BotStatus } from "../../../api/types/banker/BotStatus";
import { tr } from "../../../shared/language/tr.ts";

/** The services where the Banker also answers. The server has the same for each one. */
export type Service = "discord" | "telegram";

export const SERVICES: Service[] = ["discord", "telegram"];
export const SERVICE_NAME: Record<Service, string> = { discord: tr("Discord"), telegram: tr("Telegram") };

export const TOKEN_HELP: Record<Service, string> = {
  discord: tr("Lo da Discord al crear el bot, en su página para desarrolladores. Se guarda cifrado y no se vuelve a mostrar."),
  telegram: tr("Lo da @BotFather en Telegram al crear el bot con /newbot. Usa uno solo para Keel. Se guarda cifrado y no se vuelve a mostrar."),
};

/** What is wrong with the bot, for who can fix it and for who cannot. */
export function problemOf(s: BotStatus, service: Service, admin: boolean): string | null {
  if (s.token !== "unreadable" && !s.rejected) return null;
  if (!admin) return tr("El bot no está funcionando. Avísale a quien administra este Keel.");
  return s.rejected ? tr("{value} ya no acepta el token. Escribe uno nuevo.", { value: SERVICE_NAME[service] }) : tr("El token se guardó en otra instalación: escríbelo de nuevo.");
}
