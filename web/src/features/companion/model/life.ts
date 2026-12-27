import { COMPANIONS, type CompanionId, type Frame, type Kind } from "./companions.ts";
import { frameOf, type Mood, type State } from "./pictures.ts";
import { arc, between, fly, HALF, highest, within, type Flight } from "./steps.ts";
import { TALL, WORDS, type Place, type World } from "./world.ts";

const [WALKS, RUNS] = [58, 190];
const FASTEST = 900;
const FARTHEST = 330;
/** What happens in the chat, and for how long it is said. */
const SAID: Record<Mood, [text: string, seconds: number]> = { calm: ["", 0], thinking: ["Mmm…", 60], asking: ["¿Así está bien?", 4], happy: ["¡Listo!", 2] };
/** Between one mess and the next. */
const CLEAN = 90;

/**
 * What a companion does, without knowing what it is drawn on. It stands on places: what there is on the screen, or
 * the floor. In pixels and seconds. The app has the same life, in `Life.kt`.
 */
export class Life {
  x = 0;
  y = 0;
  direction: 1 | -1 = 1;
  state: State = "sit";
  /** Since it is in this state. */
  clock = 0;
  readonly kind: Kind;
  #world: World;
  /** What it stands on. */
  #on: unknown;
  #until = 1;
  #to = 0;
  #flight: Flight = { vx: 0, vy: 0 };
  /** What it leaps to: on its way it goes through the rest. */
  #aim: unknown;
  #talks = 0;
  #age = 0;
  #messy = 0;
  #inChat = false;
  #greeted = false;
  #mood: Mood = "calm";
  #still = false;

  constructor(id: CompanionId, world: World) {
    this.kind = COMPANIONS.find((c) => c.id === id)!.kind;
    this.#world = world;
    const floor = world.floor();
    this.#on = floor.id;
    this.x = within(floor, floor.left + (floor.right - floor.left) * (0.25 + world.random() * 0.5));
    this.y = floor.top;
  }

  /** Whether it has to be drawn often. */
  get isMoving() {
    return !["sit", "lie"].includes(this.state) || this.#talks > 0;
  }

  /** Without animations it only sits where it is put. */
  setStill(still: boolean) {
    this.#still = still;
    if (still && this.state !== "held") this.#settle();
  }

  visit(chat: boolean) {
    if (this.#inChat === chat) return;
    this.#inChat = chat;
    this.#greeted = false;
    if (!chat) this.#mood = "calm";
    if (this.#still) return this.#settle();
    if (this.state !== "held" && this.state !== "fall") this.#go("sit", chat ? 0.15 : 0.6);
  }

  feel(mood: Mood) {
    if (this.#mood === mood) return;
    this.#mood = mood;
    this.#say(...SAID[mood]);
    if (mood === "happy") this.#jump();
  }

  poke() {
    const words = WORDS[this.kind];
    this.#say(words[this.#world.random() < 0.6 ? 0 : Math.floor(this.#world.random() * words.length)]!, 1.5);
    this.#jump();
  }

  /** From now on it is where the finger is, until it is dropped. */
  hold(x: number, y: number) {
    if (this.state !== "held") {
      this.#go("held", Infinity);
      this.#say("¡Epa!", 0.9);
    }
    this.x = x;
    this.y = y;
  }

  drop(vx: number, vy: number) {
    this.#aim = undefined;
    this.#flight = { vx: between(vx, -FASTEST, FASTEST) * 0.6, vy: between(vy, -FASTEST, FASTEST) * 0.6 };
    this.#go("fall", Infinity);
    if (!this.#still) return;
    const under = highest(this.#world.places(), this.x, (top) => top >= this.y - TALL / 2);
    this.#land(under ?? this.#world.floor());
  }

  step(seconds: number) {
    this.clock += seconds;
    this.#age += seconds;
    this.#talks = Math.max(0, this.#talks - seconds);
    if (this.state === "held") return;
    if (this.state === "fall") return this.#fall(seconds);
    const place = this.#ground();
    if (!place) {
      // What it stood on is gone.
      if (this.#still) this.#land(this.#world.floor());
      else this.#go("fall", Infinity);
      return;
    }
    this.y = place.top;
    if (this.#still) {
      this.x = within(place, this.x);
      return;
    }
    if (this.state === "walk" || this.state === "run") return this.#advance(seconds, place);
    this.x = within(place, this.x);
    if (this.state === "lie" && Math.floor(this.clock / 1.6) !== Math.floor((this.clock - seconds) / 1.6)) this.#world.puff("sleepy", 30);
    if (this.clock < this.#until) return;
    if (this.state === "squat" && this.#world.mess()) {
      this.#messy = this.#age;
      this.#walkTo(this.x + this.direction * 90, place, "run");
    } else this.#decide(place);
  }

  frame = (): Frame => frameOf({ state: this.state, clock: this.clock, age: this.#age, kind: this.kind, mood: this.#mood, isTalking: this.#talks > 0, isStill: this.#still });

  /** How high it is over where it stands, while it jumps for joy. */
  get hop() {
    return this.state === "poke" && this.kind !== "dragon" ? Math.abs(Math.sin(this.clock * 9)) * 15 : 0;
  }

  #go(state: State, seconds: number) {
    this.state = state;
    this.clock = 0;
    this.#until = seconds;
  }

  #say(text: string, seconds: number) {
    this.#talks = seconds;
    this.#world.say(text, seconds);
  }

  #jump() {
    if (this.#still || this.state === "fall" || this.state === "held") return;
    this.#go("poke", 1.05);
    this.#world.puff(this.kind === "dragon" ? "fire0" : "heart", this.kind === "dragon" ? 26 : 58);
  }

  #ground = () => (this.#on === this.#world.floor().id ? this.#world.floor() : this.#world.find(this.#on));

  #walkTo(x: number, place: Place, how: "walk" | "run") {
    this.#to = within(place, x);
    this.#go(how, 20);
  }

  #advance(seconds: number, place: Place) {
    this.#to = within(place, this.#to);
    const left = this.#to - this.x;
    const step = (this.state === "run" ? RUNS : WALKS) * seconds;
    if (Math.abs(left) > 1) this.direction = left < 0 ? -1 : 1;
    this.x += Math.sign(left) * Math.min(step, Math.abs(left));
    if (Math.abs(left) <= step || this.clock > this.#until) this.#decide(place);
  }

  /** In an arc, to stand on something. */
  #leap(to: Place, x: number) {
    this.#flight = arc(this.x, this.y, within(to, x), to.top);
    this.direction = this.#flight.vx < 0 ? -1 : 1;
    this.#aim = to.id;
    this.#go("fall", Infinity);
  }

  #fall(seconds: number) {
    const before = this.y;
    const floor = this.#world.floor();
    Object.assign(this, fly(this, this.#flight, floor, seconds));
    if (this.#flight.vy <= 0) return;
    const places = this.#aim === undefined ? this.#world.places() : [this.#world.find(this.#aim)];
    const hit = highest(places, this.x, (top) => before <= top + 4 && this.y >= top);
    if (hit) this.#land(hit);
    else if (this.y >= floor.top) this.#land(floor);
  }

  #land(place: Place) {
    const hard = this.#flight.vy > 700;
    this.#flight = { vx: 0, vy: 0 };
    this.#aim = undefined;
    this.#on = place.id;
    this.y = place.top;
    this.x = within(place, this.x);
    if (hard && !this.#still) this.#world.puff("spark", 6);
    this.#go("sit", this.#inChat ? 0.1 : 0.7);
  }

  /** At once, where it has to be. */
  #settle() {
    const seat = this.#inChat ? this.#world.seat() : undefined;
    if (seat) this.x = seat.right - HALF;
    this.#land(seat ?? this.#ground() ?? this.#world.floor());
    if (seat) this.direction = -1;
  }

  #decide(place: Place) {
    if (this.#inChat) return this.#attend(place);
    const { random } = this.#world;
    const anywhere = () => place.left + random() * (place.right - place.left);
    const n = random();
    if (n < 0.36) this.#walkTo(anywhere(), place, "walk");
    else if (n < 0.44) this.#walkTo(anywhere(), place, "run");
    else if (n < 0.7) this.#go("sit", 2 + random() * 4);
    else if (n < 0.84) this.#go("lie", 6 + random() * 8);
    else if (n < 0.89 && this.#age - this.#messy > CLEAN) this.#go("squat", 2.2);
    else this.#climb(place);
  }

  #climb(place: Place) {
    const { random } = this.#world;
    const floor = this.#world.floor();
    const near = this.#world.places().filter((p) => p.id !== place.id && Math.abs(p.top - this.y) < FARTHEST);
    const goesDown = place.id !== floor.id && (random() < 0.4 || !near.length);
    const to = goesDown ? floor : near[Math.floor(random() * near.length)];
    if (to) this.#leap(to, this.x + (random() - 0.5) * 160);
    else this.#go("sit", 2);
  }

  /** In the chat, it goes to its corner and stays there with whoever writes. */
  #attend(place: Place) {
    const seat = this.#world.seat();
    if (!seat) return this.#go("sit", 1);
    const corner = seat.right - HALF;
    if (place.id === seat.id) {
      if (Math.abs(this.x - corner) > 6) return this.#walkTo(corner, seat, "run");
      this.x = corner;
      this.direction = -1;
      if (!this.#greeted && this.#mood === "calm") this.#say("¡Hola!", 2);
      this.#greeted = true;
      return this.#go("sit", 3);
    }
    if (place.id !== this.#world.floor().id || Math.abs(this.x - corner) < 130) return this.#leap(seat, corner);
    const before = within(place, corner - 90);
    if (Math.abs(before - this.x) < 8) return this.#leap(seat, corner);
    this.#walkTo(before, place, "run");
  }
}
