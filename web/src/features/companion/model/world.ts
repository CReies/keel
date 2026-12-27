import { HEIGHT, WIDTH, type Extra } from "./companions.ts";

/** What a companion stands on and what it is drawn with. */
export type Place = { id: unknown; top: number; left: number; right: number };
export type World = {
  /** Always there. */
  floor(): Place;
  /** What it can stand on, besides the floor. */
  places(): Place[];
  /** Where one of them is now, if it is still in sight. */
  find(id: unknown): Place | undefined;
  /** On what it is written to the Banker. */
  seat(): Place | undefined;
  say(text: string, seconds: number): void;
  /** Something small that leaves it: `up` is how high over its feet. */
  puff(what: Extra, up: number): void;
  /** Whether there was room for one more. */
  mess(): boolean;
  random(): number;
};
/** Each pixel of the drawings, in pixels of the screen. */
export const SCALE = 2;
export const WIDE = WIDTH * SCALE;
export const TALL = HEIGHT * SCALE;

export const WORDS = {
  dog: ["¡Guau!", "¿Jugamos?", "¡Guau, guau!"],
  cat: ["Miau", "Prrr…", "¿Y mi comida?"],
  dragon: ["¡Grrr!", "¡Fuego!", "Cuido tu tesoro"],
};
