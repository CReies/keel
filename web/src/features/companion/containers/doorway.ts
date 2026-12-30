import { DOOR, doorAt, isNear, type Point } from "../model/den.ts";

/** The door on the page: where it is, and whether it is open. */
export class Doorway {
  #element: SVGSVGElement;
  #at: Point = { x: 0, y: 0 };
  #hide?: ReturnType<typeof setTimeout>;

  constructor(element: SVGSVGElement) {
    this.#element = element;
  }

  /** `floor` is where the page ends. */
  show(floor: { top: number; right: number }) {
    clearTimeout(this.#hide);
    this.#at = doorAt(document.querySelector("[data-den] .face")?.getBoundingClientRect(), floor);
    this.#element.style.translate = `${this.#at.x - DOOR / 2}px ${this.#at.y - DOOR / 2}px`;
    this.#element.classList.add("on");
  }

  /** Opens it if that is near enough to go in. */
  open(finger: Point): boolean {
    const near = isNear(finger, this.#at);
    this.#element.classList.toggle("open", near);
    return near;
  }

  hide(after = 0) {
    clearTimeout(this.#hide);
    this.#hide = setTimeout(() => this.#element.classList.remove("on", "open"), after);
  }

  close = () => clearTimeout(this.#hide);
}
