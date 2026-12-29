import { expect, test } from "vitest";
import type { Category } from "../../../api/types/categories/Category";
import { breakdown, DOTS, dotOf, dotsOf, percents, percentText, readInside, ringOf, slicePath, slicesOf, spread, withInside } from "./breakdown.ts";
import { THEMES } from "../../appearance/model/themes.ts";

const category = (id: string, parent_id: string | null = null): Category => ({ id, name: id.toUpperCase(), parent_id, kind: "expense", archived: false, system: false });
const categories = [category("daily"), category("market", "daily"), category("taxi", "daily"), category("games"), category("arcade", "games"), category("home")];
const spent = (category_id: string | null, total: number, previous = 0) => ({ category_id, total, previous });

test("the ring and the dots leave nothing out", () => {
  const slices = slicesOf(breakdown([spent("market", 9_960), spent("games", 30), spent("home", 10)], categories));
  const dots = dotsOf(slices);
  expect(dots).toHaveLength(DOTS);
  // Two very small ones are next to each other, in order.
  expect([...new Set(dots)]).toEqual(slices);
  // Neither do they cover each other, and what is large enough stays where it was.
  const ring = spread(slices);
  for (const s of ring) expect((s.to - s.from) * 2 * Math.PI * 0.83).toBeGreaterThan(ringOf(s).width);
  expect(ring.at(-1)!.to).toBeCloseTo(1);
  const even = slicesOf(breakdown([spent("market", 60), spent("games", 40)], categories));
  spread(even).forEach((s, i) => expect(s.to).toBeCloseTo(even[i]!.to));
  expect(ringOf(slices[0]!, true).path).toMatch(/Z$/);
  expect(ringOf(slices[0]!).path).not.toMatch(/Z$/);
  // Those with the same color have another shape.
  const looks = THEMES.find((t) => t.id === "dots")!.light.hues.map((h, i) => `${h} ${dotOf(i)}`);
  expect(new Set(looks).size).toBe(8);
});

test("the points always add up to 100", () => {
  expect(percents([1, 1, 1])).toEqual([34, 33, 33]);
  expect(percents([99_999, 1])).toEqual([100, 0]);
  expect(percents([])).toEqual([]);
  expect(percents([0, 0])).toEqual([0, 0]);
  for (let n = 1; n < 40; n++) {
    const values = Array.from({ length: n }, (_, i) => ((i * 7919) % 1000) + 1);
    expect(percents(values).reduce((a, p) => a + p, 0)).toBe(100);
  }
  expect([percentText(0), percentText(12)]).toEqual(["<1\u00a0%", "12\u00a0%"]);
});

test("adds each subcategory to its main one, and nothing is lost", () => {
  const expenses = [spent("market", 500, 100), spent("daily", 100), spent("arcade", 300), spent("taxi", 0, 80), spent(null, 100), spent("home", 0, 900)];
  const b = breakdown(expenses, categories);
  expect(b.parts.map((p) => [p.id, p.total, p.previous, p.percent, p.opens])).toEqual([
    ["daily", 600, 180, 60, true],
    ["games", 300, 0, 30, true],
    [null, 100, 0, 10, false],
  ]);
  expect(b.spent).toBe(1000);
  const inside = breakdown(expenses, categories, "daily");
  expect(inside.parts.map((p) => [p.id, p.name, p.total, p.percent, p.direct])).toEqual([
    ["market", "MARKET", 500, 83, false],
    ["daily", "DAILY (general)", 100, 17, true],
  ]);
  expect(inside.spent).toBe(b.parts[0]!.total);
});

test("a category given back more than spent stays out of the percentages", () => {
  const b = breakdown([spent("market", 400), spent("home", -100), spent("arcade", 100)], categories);
  expect(b.parts.map((p) => p.percent)).toEqual([80, 20]);
  expect(b.refunds.map((p) => [p.id, p.total])).toEqual([["home", -100]]);
  expect(b.spent + b.refunds[0]!.total).toBe(400);
  // Inside its main one it only lowers the total.
  expect(breakdown([spent("market", 400), spent("taxi", -100)], categories).parts[0]!.total).toBe(300);
});

test("the pie says the same as the bars, with few slices", () => {
  const many = Array.from({ length: 9 }, (_, i) => category(`c${i}`));
  const b = breakdown(many.map((c, i) => spent(c.id, 100 - i, i)), many);
  const slices = slicesOf(b);
  expect(slices).toHaveLength(6);
  expect(slices.at(-1)).toMatchObject({ name: "Otras (4)", hue: null });
  for (const key of ["total", "previous", "percent"] as const) {
    expect(slices.reduce((a, s) => a + s[key], 0)).toBe(b.parts.reduce((a, p) => a + p[key], 0));
  }
  expect(slices.at(-1)!.to).toBeCloseTo(1);
  expect(new Set(slices.map((s) => s.hue)).size).toBe(6);
  expect(slicesOf(breakdown(many.slice(0, 6).map((c) => spent(c.id, 1)), many)).every((s) => s.parts.length === 1)).toBe(true);
  expect(slicesOf(breakdown([], many))).toEqual([]);
});

test("a category keeps its color when the amounts change", () => {
  const hues = (...e: [string, number][]) => Object.fromEntries(slicesOf(breakdown(e.map(([id, v]) => spent(id, v)), categories)).map((s) => [s.key, s.hue]));
  const before = hues(["market", 5], ["games", 9], ["home", 1]);
  expect(hues(["market", 9], ["games", 1], ["home", 5])).toEqual(before);
  expect(hues(["games", 1], ["home", 5])).toEqual({ games: before.games, home: before.home });
});

test("draws a whole circle and arcs of more than half", () => {
  expect(slicePath({ from: 0, to: 1 })).not.toContain("L");
  expect(slicePath({ from: 0, to: 0.75 })).toBe("M0 0L0.00000 -1.00000A1 1 0 1 1 -1.00000 0.00000Z");
  expect(slicePath({ from: 0.75, to: 1 })).toContain("A1 1 0 0 1");
});

test("the open category survives in the address", () => {
  const inside = { currency: "USD", id: "a b&c" } as const;
  const path = withInside("/?desde=2027-01-01&hasta=2027-01-31", inside);
  expect(readInside(path.slice(1))).toEqual(inside);
  expect(withInside(path, null)).toBe("/?desde=2027-01-01&hasta=2027-01-31");
  expect(withInside("/", null)).toBe("/");
  for (const s of ["", "?dentro=", "?dentro=pesos.a", "?dentro=COP."]) expect(readInside(s)).toBeNull();
});
