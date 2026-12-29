import type { Companion } from "../../../api/types/companion/Companion";
import type { Frame } from "../../../api/types/companion/Frame";
import type { Gift } from "../../../api/types/companion/Gift";
import type { Pace } from "../../../api/types/companion/Pace";
import { COMPANIONS, FRAMES, type Extra, type Kind } from "./companions.ts";
import { tr } from "../../../shared/language/tr.ts";

/** How it is, whoever drew it. */
export type Character = { says: readonly string[]; pace: Pace; gives: Gift };
/** Somebody who can keep the Banker company: one of Keel, or one that the person brought. */
export type Friend = { id: string; name: string; character: Character; own?: Companion };

const WORDS: Record<Kind, readonly string[]> = {
  dog: [tr("¡Guau!"), tr("¿Jugamos?"), tr("¡Guau, guau!")],
  cat: [tr("Miau"), "Prrr…", tr("¿Y mi comida?")],
  dragon: [tr("¡Grrr!"), tr("¡Fuego!"), tr("Cuido tu tesoro")],
};

export const FRIENDS: Friend[] = COMPANIONS.map(({ id, name, kind }) => ({ id, name, character: { says: WORDS[kind], pace: "walks", gives: kind === "dragon" ? "fire" : "hearts" } }));

export const friendOf = (own: Companion): Friend => ({ id: own.id, name: own.name, character: own, own });

/** Those that a person brings are named like this, and Keel never calls one of its own so. */
export const isOwn = (id: string) => id.startsWith("own-");

/** What leaves it when it is touched, and how high. */
export const LEAVES: Record<Gift, [what: Extra, up: number]> = { hearts: ["heart", 58], fire: ["fire0", 26], sparks: ["spark", 58] };

/** Where a drawing is in the picture of whoever it is of, and how many there are in it. */
export function cellOf(frame: Frame, { id, own }: Friend) {
  const column = FRAMES.indexOf(frame);
  if (own) return { column: own.cells[column] ?? 0, row: 0, columns: own.frames.length, rows: 1 };
  // Under the ones of Keel is what they leave behind.
  return { column, row: COMPANIONS.findIndex((c) => c.id === id), columns: FRAMES.length, rows: COMPANIONS.length + 1 };
}

const GIFTS: Record<Gift, string> = { hearts: tr("corazones"), fire: tr("fuego"), sparks: tr("chispas") };
const ended = (text: string) => (/[.!?…]$/.test(text) ? text : `${text}.`);
export const aboutOf = (c: Companion) => [c.description && ended(c.description), tr("Contesta «{says}» y suelta {gift}.", { says: c.says[0] ?? "", gift: GIFTS[c.gives] })].filter(Boolean).join(" ");

const NAMES: Record<Frame, string> = {
  walk0: tr("Camina 1"), walk1: tr("Camina 2"), walk2: tr("Camina 3"), walk3: tr("Camina 4"), run0: tr("Corre 1"), run1: tr("Corre 2"),
  sit0: tr("Sentada"), sit1: tr("Sentada 2"), blink: tr("Parpadea"), talk: tr("Habla"), think: tr("Piensa"), sleep0: tr("Dormida"), sleep1: tr("Dormida 2"),
  held0: tr("Alzada 1"), held1: tr("Alzada 2"), fall: tr("Salta"), happy: tr("Feliz"), squat: tr("Agachada"), roar: tr("Ruge"),
};
export const nameOf = (frame: Frame) => NAMES[frame];
