import type { BotStatus } from "../../../api/types/BotStatus";

/** The services where the Banker also answers. The server has the same for each one. */
export type Service = "discord" | "telegram";

export const SERVICES: Service[] = ["discord", "telegram"];
export const SERVICE_NAME: Record<Service, string> = { discord: "Discord", telegram: "Telegram" };

export const TOKEN_HELP: Record<Service, string> = {
  discord: "Lo da Discord al crear el bot, en su página para desarrolladores. Se guarda cifrado y no se vuelve a mostrar.",
  telegram: "Lo da @BotFather en Telegram al crear el bot con /newbot. Usa uno solo para Keel. Se guarda cifrado y no se vuelve a mostrar.",
};

/** What is wrong with the bot, for who can fix it and for who cannot. */
export function problemOf(s: BotStatus, service: Service, admin: boolean): string | null {
  if (s.token !== "unreadable" && !s.rejected) return null;
  if (!admin) return "El bot no está funcionando. Avísale a quien administra este Keel.";
  return s.rejected ? `${SERVICE_NAME[service]} ya no acepta el token. Escribe uno nuevo.` : "El token se guardó en otra instalación: escríbelo de nuevo.";
}
