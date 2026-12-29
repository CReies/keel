import { COMPANIONS, EXTRAS, HEIGHT, WIDTH, type Extra } from "../model/companions.ts";
import { cellOf, type Friend } from "../model/friends.ts";
import { Life } from "../model/life.ts";
import { TALL, WIDE, type Place, type World } from "../model/world.ts";
import { tr } from "../../../shared/language/tr.ts";

/** What may have an edge to stand on. */
const PIECES = "main :is(section, article, form, li, table, .button, .track, .chart, .card-row, .panel)";
const NARROWEST = 90;
const MOST = 40;
const MESSES = 2;
/** Between two pictures, in milliseconds: while it moves and at rest. */
const [OFTEN, SELDOM] = [30, 200];

/** Whether its upper edge is seen. */
function hasEdge(e: Element) {
  const s = getComputedStyle(e);
  const isClear = (color: string) => color === "transparent" || color === "rgba(0, 0, 0, 0)";
  return (parseFloat(s.borderTopWidth) > 0 && !isClear(s.borderTopColor)) || !isClear(s.backgroundColor);
}

/** Puts a life on the page: it reads where things are, draws it and lets it be grabbed. */
export class Stage {
  readonly life: Life;
  #host: HTMLElement;
  #who: Friend;
  #canvas: HTMLCanvasElement;
  #says: HTMLElement;
  #away: HTMLElement;
  #picture = new Image();
  /** The one of Keel, with what it leaves behind. */
  #sheet = "";
  #shown = "";
  #open = new AbortController();
  #quiet?: ReturnType<typeof setTimeout>;
  #hide?: ReturnType<typeof setTimeout>;
  #next?: ReturnType<typeof setTimeout>;
  #frame = 0;
  #last = performance.now();
  /** The small things it leaves around. */
  #small: HTMLElement[] = [];

  constructor(host: HTMLElement, who: Friend) {
    this.#host = host;
    this.#who = who;
    this.#canvas = host.querySelector("canvas")!;
    this.#says = host.querySelector(".says")!;
    this.#away = host.querySelector(".put-away")!;
    [this.#canvas.width, this.#canvas.height] = [WIDTH, HEIGHT];
    this.life = new Life(who.character, this.#world());
    this.#grab();
    // What it stands on moves with the page.
    addEventListener("scroll", () => this.#tick(), { passive: true, signal: this.#open.signal });
    addEventListener("resize", () => this.#tick(), { signal: this.#open.signal });
    this.#tick();
  }

  wear(picture: string, sheet: string) {
    this.#sheet = sheet;
    this.#picture.onload = () => {
      this.#shown = "";
      this.#draw();
    };
    this.#picture.src = picture;
  }

  close() {
    this.#open.abort();
    [this.#quiet, this.#hide, this.#next].forEach(clearTimeout);
    cancelAnimationFrame(this.#frame);
    this.#small.forEach((e) => e.remove());
  }

  #world(): World {
    const floor = (): Place => {
      const bar = document.querySelector(".bottom-bar")?.getBoundingClientRect();
      const side = document.querySelector(".sidebar")?.getBoundingClientRect();
      return { id: "floor", top: Math.round(bar?.top ?? innerHeight), left: side?.right ?? 0, right: document.documentElement.clientWidth };
    };
    const placeOf = (e: Element): Place | undefined => {
      const r = e.getBoundingClientRect();
      // It fits over it, and the floor is further down.
      const fits = e.isConnected && r.width >= NARROWEST && r.top > TALL && r.top < floor().top - 12;
      return fits ? { id: e, top: Math.round(r.top), left: r.left, right: r.right } : undefined;
    };
    return {
      floor,
      places() {
        const found: Place[] = [];
        for (const e of document.querySelectorAll(PIECES)) {
          const place = placeOf(e);
          if (place && hasEdge(e)) found.push(place);
          if (found.length === MOST) break;
        }
        return found;
      },
      find: (id) => placeOf(id as Element),
      seat() {
        const e = document.querySelector(".composer-place > *");
        return e ? placeOf(e) : undefined;
      },
      say: (text, seconds) => this.#say(text, seconds),
      puff: (what, up) => this.#puff(what, up),
      mess: () => this.#mess(),
      random: Math.random,
    };
  }

  /** Thirty times a second is enough, and at rest much less. Out of sight the browser stops it. */
  #tick() {
    clearTimeout(this.#next);
    cancelAnimationFrame(this.#frame);
    this.#frame = requestAnimationFrame((now) => {
      const seconds = Math.min(now - this.#last, SELDOM * 1.5) / 1000;
      this.#last = now;
      // In small steps, not to go through what it falls on.
      for (let left = seconds; left > 0; left -= 0.05) this.life.step(Math.min(left, 0.05));
      this.#draw();
      this.#next = setTimeout(() => this.#tick(), this.life.isMoving ? OFTEN : SELDOM);
    });
  }

  #draw() {
    const { life } = this;
    const frame = life.frame();
    if (frame !== this.#shown && this.#picture.complete && this.#picture.naturalWidth) {
      const { column, row } = cellOf(frame, this.#who);
      const c = this.#canvas.getContext("2d")!;
      c.clearRect(0, 0, WIDTH, HEIGHT);
      c.drawImage(this.#picture, column * WIDTH, row * HEIGHT, WIDTH, HEIGHT, 0, 0, WIDTH, HEIGHT);
      this.#shown = frame;
    }
    this.#host.style.transform = `translate(${Math.round(life.x)}px, ${Math.round(life.y - life.hop)}px)`;
    this.#canvas.style.scale = `${life.direction} 1`;
    // Whole, even next to an edge.
    for (const e of [this.#says, this.#away]) {
      const half = e.offsetWidth / 2 + 8;
      e.style.left = `${Math.max(half - life.x, Math.min(0, document.documentElement.clientWidth - half - life.x))}px`;
    }
  }

  #say(text: string, seconds: number) {
    clearTimeout(this.#quiet);
    if (text) this.#says.textContent = text;
    this.#says.classList.toggle("on", text !== "");
    this.#quiet = setTimeout(() => this.#says.classList.remove("on"), seconds * 1000);
  }

  /** One of the small drawings, with its feet there. Outside of it, so that it does not follow it. */
  #put(what: Extra, x: number, y: number, name: string) {
    const e = document.createElement("i");
    e.className = `companion-small ${name}`;
    e.setAttribute("aria-hidden", "true");
    e.style.backgroundImage = `url("${this.#sheet}")`;
    e.style.backgroundPosition = `${-EXTRAS.indexOf(what) * WIDE}px ${-COMPANIONS.length * TALL}px`;
    e.style.left = `${x - WIDE / 2}px`;
    e.style.top = `${y - TALL}px`;
    this.#host.after(e);
    this.#small.push(e);
    return e;
  }

  #take(e: HTMLElement) {
    e.remove();
    this.#small = this.#small.filter((x) => x !== e);
  }

  #puff(what: Extra, up: number) {
    const { x, y, direction } = this.life;
    const fire = what === "fire0";
    const e = this.#put(what, fire ? x + direction * 44 : x + 8, y - up, fire ? "fire" : "puff");
    if (fire) e.style.scale = `${direction} 1`;
    setTimeout(() => this.#take(e), 1000);
  }

  #mess() {
    if (this.#small.filter((e) => e.classList.contains("mess")).length >= MESSES) return false;
    const { x, y, direction } = this.life;
    // On the page and not on the screen: it stays where it was left.
    const e = this.#put("poop", x - direction * 24 + scrollX, y + scrollY, "mess");
    const timer = setTimeout(() => this.#take(e), 25_000);
    e.addEventListener("click", () => {
      clearTimeout(timer);
      this.#take(e);
      this.#say(tr("Uy, gracias"), 1.5);
    });
    return true;
  }

  #grab() {
    type Point = [at: number, x: number, y: number];
    let from: Point | undefined;
    let trail: Point[] = [];
    const listen = (name: "pointerdown" | "pointermove" | "pointerup" | "pointercancel", f: (e: PointerEvent) => void) =>
      this.#canvas.addEventListener(name, f, { signal: this.#open.signal });
    listen("pointerdown", (e) => {
      from = [e.timeStamp, e.clientX, e.clientY];
      trail = [];
      this.#canvas.setPointerCapture(e.pointerId);
    });
    listen("pointermove", (e) => {
      if (!from) return;
      if (this.life.state !== "held" && Math.hypot(e.clientX - from[1], e.clientY - from[2]) < 6) return;
      this.life.hold(e.clientX, e.clientY + TALL * 0.6);
      trail = [...trail.slice(-4), [e.timeStamp, e.clientX, e.clientY]];
      this.#tick();
    });
    const drop = (e: PointerEvent) => {
      if (!from) return;
      from = undefined;
      if (this.life.state !== "held") {
        this.life.poke();
        this.#offer();
      } else {
        const [first, last] = [trail[0]!, trail.at(-1)!];
        const time = Math.max((last[0] - first[0]) / 1000, 0.016);
        // It is only thrown if the finger was still moving.
        const thrown = e.timeStamp - last[0] < 80;
        this.life.drop(thrown ? (last[1] - first[1]) / time : 0, thrown ? (last[2] - first[2]) / time : 0);
      }
      this.#tick();
    };
    listen("pointerup", drop);
    listen("pointercancel", drop);
  }

  /** For a while, how to put it away. */
  #offer() {
    this.#away.classList.add("on");
    clearTimeout(this.#hide);
    this.#hide = setTimeout(() => this.#away.classList.remove("on"), 3500);
  }
}
