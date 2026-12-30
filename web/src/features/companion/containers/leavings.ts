import { COMPANIONS, EXTRAS, type Extra } from "../model/companions.ts";
import { TALL, WIDE } from "../model/world.ts";

const MESSES = 2;
type Spot = { x: number; y: number; direction: number };

/** The small things it leaves around, outside of it so that they do not follow it. */
export class Leavings {
  /** The picture of Keel where they are drawn. */
  sheet = "";
  #host: HTMLElement;
  #all: HTMLElement[] = [];

  constructor(host: HTMLElement) {
    this.#host = host;
  }

  clear() {
    this.#all.forEach((e) => e.remove());
  }

  puff(what: Extra, up: number, { x, y, direction }: Spot) {
    const fire = what === "fire0";
    const e = this.#put(what, fire ? x + direction * 44 : x + 8, y - up, fire ? "fire" : "puff");
    if (fire) e.style.scale = `${direction} 1`;
    setTimeout(() => this.#take(e), 1000);
  }

  /** Whether there was room for one more. */
  mess({ x, y, direction }: Spot, onCleaned: () => void) {
    if (this.#all.filter((e) => e.classList.contains("mess")).length >= MESSES) return false;
    // On the page and not on the screen: it stays where it was left.
    const e = this.#put("poop", x - direction * 24 + scrollX, y + scrollY, "mess");
    const timer = setTimeout(() => this.#take(e), 25_000);
    e.addEventListener("click", () => {
      clearTimeout(timer);
      this.#take(e);
      onCleaned();
    });
    return true;
  }

  /** One of the small drawings, with its feet there. */
  #put(what: Extra, x: number, y: number, name: string) {
    const e = document.createElement("i");
    e.className = `companion-small ${name}`;
    e.setAttribute("aria-hidden", "true");
    e.style.backgroundImage = `url("${this.sheet}")`;
    e.style.backgroundPosition = `${-EXTRAS.indexOf(what) * WIDE}px ${-COMPANIONS.length * TALL}px`;
    e.style.left = `${x - WIDE / 2}px`;
    e.style.top = `${y - TALL}px`;
    this.#host.after(e);
    this.#all.push(e);
    return e;
  }

  #take(e: HTMLElement) {
    e.remove();
    this.#all = this.#all.filter((x) => x !== e);
  }
}
