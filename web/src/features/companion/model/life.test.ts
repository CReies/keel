import { expect, test } from "vitest";
import { FRAMES } from "./companions.ts";
import { FRIENDS, type Character } from "./friends.ts";
import { Life } from "./life.ts";
import { WIDE, type Place, type World } from "./world.ts";

const be = (id: string): Character => FRIENDS.find((f) => f.id === id)!.character;
const FLOOR: Place = { id: "floor", top: 800, left: 0, right: 390 };
const SHELF: Place = { id: "shelf", top: 500, left: 20, right: 300 };
const SEAT: Place = { id: "seat", top: 700, left: 10, right: 380 };

function world(random: () => number, places = [SHELF, SEAT]) {
  const told: string[] = [];
  const w: World & { all: Place[]; told: string[] } = {
    all: places, told,
    floor: () => FLOOR, places: () => w.all, find: (id) => w.all.find((p) => p.id === id), seat: () => w.all.find((p) => p.id === "seat"),
    say: (text) => void told.push(text), puff: (what) => void told.push(what), mess: () => told.push("mess") > 0, random,
  };
  return w;
}
/** Always the same luck for the same number. */
function luck(seed: number) {
  let n = seed;
  return () => ((n = (n * 16807) % 2147483647) - 1) / 2147483646;
}
const live = (life: Life, seconds: number, each = () => {}) => {
  for (let t = 0; t < seconds; t += 0.033) {
    life.step(0.033);
    each();
  }
};

test("whatever it does, it stays on the screen, does all it knows and always has a picture", () => {
  const seen = new Set<string>();
  for (const { id } of FRIENDS) {
    const w = world(luck(id.length * 991 + 7));
    const life = new Life(be(id), w);
    const wrong: unknown[] = [];
    live(life, 600, () => {
      seen.add(life.state);
      const inside = life.x >= WIDE / 2 - 1 && life.x <= 390 - WIDE / 2 + 1 && life.y <= FLOOR.top;
      if (!inside || !FRAMES.includes(life.frame())) wrong.push([id, life.x, life.y, life.frame()]);
    });
    // One check for each companion: one for each step takes seconds.
    expect(wrong).toEqual([]);
  }
  expect([...seen].sort()).toEqual(["fall", "lie", "run", "sit", "squat", "walk"]);
});

test("in the chat it goes to its corner, over what is written, and stays there", () => {
  for (let seed = 1; seed < 30; seed++) {
    const life = new Life(be("calico"), world(luck(seed * 77)));
    live(life, seed % 12);
    life.visit(true);
    live(life, 12);
    expect([life.x, life.y, life.direction, life.state]).toEqual([SEAT.right - WIDE / 2, SEAT.top, -1, "sit"]);
  }
});

test("dropped, it lands on what is under it", () => {
  const life = new Life(be("mutt"), world(() => 0.5));
  life.hold(150, 200);
  expect(life.frame()).toMatch(/^held/);
  life.drop(0, 0);
  live(life, 1);
  expect(life.y).toBe(SHELF.top);
  life.hold(350, 200);
  life.drop(0, 0);
  live(life, 1);
  expect(life.y).toBe(SEAT.top);
});

test("it falls when what it stood on is gone", () => {
  const w = world(() => 0.5);
  const life = new Life(be("tabby"), w);
  life.hold(150, 480);
  life.drop(0, 0);
  live(life, 0.4);
  expect(life.y).toBe(SHELF.top);
  w.all = [];
  live(life, 1.5);
  expect(life.y).toBe(FLOOR.top);
});

test("it answers when it is touched, and the dragon with fire", () => {
  for (const [id, puff] of [["siamese", "heart"], ["dragon", "fire0"]] as const) {
    const w = world(() => 0.3);
    const life = new Life(be(id), w);
    life.poke();
    expect(w.told).toHaveLength(2);
    expect(w.told).toContain(puff);
    expect(life.state).toBe("poke");
  }
});

test("without animations it does not move, except to where it is put", () => {
  const w = world(luck(5));
  const life = new Life(be("collie"), w);
  life.setStill(true);
  const at = [life.x, life.y];
  live(life, 120, () => expect([life.x, life.y, life.frame()]).toEqual([...at, "sit0"]));
  life.poke();
  expect(life.state).toBe("sit");
  life.hold(150, 300);
  life.drop(0, 0);
  expect([life.y, life.state]).toEqual([SHELF.top, "sit"]);
  life.visit(true);
  expect([life.x, life.y]).toEqual([SEAT.right - WIDE / 2, SEAT.top]);
});

test("it says what happens in the chat once", () => {
  const w = world(() => 0.5);
  const life = new Life(be("mutt"), w);
  for (const mood of ["thinking", "thinking", "asking", "happy"] as const) life.feel(mood);
  expect(w.told).toEqual(["Mmm…", "¿Así está bien?", "¡Listo!", "heart"]);
});

test("whoever runs more, runs more", () => {
  const time = (pace: Character["pace"]) => {
    const spent = { walk: 0, run: 0 };
    const life = new Life({ says: ["Hey"], pace, gives: "sparks" }, world(luck(991)));
    live(life, 900, () => (life.state === "walk" || life.state === "run") && spent[life.state]++);
    return spent;
  };
  const [walks, runs] = [time("walks"), time("runs")];
  expect(walks.walk).toBeGreaterThan(walks.run);
  expect(runs.run).toBeGreaterThan(walks.run);
  expect(runs.walk).toBeLessThan(walks.walk);
});
