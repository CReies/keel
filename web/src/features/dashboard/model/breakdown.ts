import type { Category } from "../../../api/types/categories/Category";
import type { CategoryExpense } from "../../../api/types/dashboard/CategoryExpense";
import type { Currency } from "../../../api/types/shared/Currency";
import { tr } from "../../../shared/language/tr.ts";

/** Expenses of a main category with its subcategories, or of a single one. */
export interface Part {
  /** Empty for what has no category. */
  id: string | null;
  name: string;
  total: number;
  previous: number;
  /** Of what was spent, in whole points: together they are 100. Zero if it is less than half a point. */
  percent: number;
  /** Something was spent in its subcategories: there is more to see inside. */
  opens: boolean;
  /** What is in the category itself, seen from inside. */
  direct: boolean;
  /** Its place among its siblings, which does not depend on what was spent. */
  place: number;
}

export interface Breakdown {
  /** From most to least. */
  parts: Part[];
  /** More was given back than spent: they fit in no pie and have no percentage. */
  refunds: Part[];
  /** What the parts add up to. With the refunds, everything spent. */
  spent: number;
}

/** Whole points that add up to exactly 100: the ones left go to the largest remainders. */
export function percents(values: number[]): number[] {
  const total = values.reduce((a, v) => a + v, 0);
  if (total <= 0) return values.map(() => 0);
  const exact = values.map((v) => (v / total) * 100);
  const points = exact.map(Math.floor);
  const missing = 100 - points.reduce((a, p) => a + p, 0);
  const order = exact.map((v, i) => [v - points[i]!, i] as const).sort((a, b) => b[0] - a[0] || a[1] - b[1]);
  for (const [, i] of order.slice(0, missing)) points[i]!++;
  return points;
}

export const percentText = (percent: number) => (percent ? `${percent}\u00a0%` : "<1\u00a0%");

/** By main category or, inside one, by its subcategories. */
export function breakdown(expenses: CategoryExpense[], categories: Category[], inside: string | null = null): Breakdown {
  const known = new Map(categories.map((c) => [c.id, c]));
  const groupOf = (id: string | null) => (id && known.get(id)?.parent_id) || id;
  const groups = new Map<string | null, Omit<Part, "percent">>();
  for (const e of expenses) {
    const group = groupOf(e.category_id);
    if (inside !== null && group !== inside) continue;
    const id = inside === null ? group : e.category_id;
    const direct = inside !== null && id === inside;
    const category = id === null ? undefined : known.get(id);
    const name = id === null ? tr("Sin categoría") : (category?.name ?? tr("Otra categoría"));
    const own = groups.get(id) ?? { id, name: direct ? `${name} (general)` : name, total: 0, previous: 0, opens: false, direct, place: placeOf(category, categories) };
    own.total += e.total;
    own.previous += e.previous;
    if (inside === null && id !== e.category_id && e.total) own.opens = true;
    groups.set(id, own);
  }
  const all = [...groups.values()].filter((p) => p.total).sort((a, b) => b.total - a.total);
  const positive = all.filter((p) => p.total > 0);
  const points = percents(positive.map((p) => p.total));
  return {
    parts: positive.map((p, i) => ({ ...p, percent: points[i]! })),
    refunds: all.filter((p) => p.total < 0).map((p) => ({ ...p, percent: 0 })),
    spent: positive.reduce((a, p) => a + p.total, 0),
  };
}

/** The first place is for what has no siblings: no category, or the category itself. */
function placeOf(category: Category | undefined, categories: Category[]) {
  if (!category) return 0;
  return 1 + categories.filter((c) => c.kind === category.kind && c.parent_id === category.parent_id).indexOf(category);
}

export const SLICES = 6;
export const HUES = 8;

export interface Slice {
  key: string;
  name: string;
  total: number;
  previous: number;
  percent: number;
  /** Empty for the rest, which has a neutral color. */
  hue: number | null;
  /** One, or the ones grouped together. */
  parts: Part[];
  /** Where it begins and ends, as a fraction of the pie. */
  from: number;
  to: number;
}

/** Few slices: from the sixth on, they go together if there are more. */
export function slicesOf({ parts, spent }: Breakdown): Slice[] {
  const shown = parts.length > SLICES ? parts.slice(0, SLICES - 1) : parts;
  const rest = parts.slice(shown.length);
  const sum = (key: "total" | "previous" | "percent", list: Part[]) => list.reduce((a, p) => a + p[key], 0);
  // Each category keeps its color from one period to another, unless another one on screen has it.
  const taken = new Set<number>();
  const hues = new Map<Part, number>();
  for (const p of [...shown].sort((a, b) => a.place - b.place)) {
    let hue = p.place % HUES;
    while (taken.has(hue)) hue = (hue + 1) % HUES;
    taken.add(hue);
    hues.set(p, hue);
  }
  let end = 0;
  const slice = (key: string, name: string, hue: number | null, list: Part[]): Slice => {
    const [total, from] = [sum("total", list), end];
    end += total / spent;
    return { key, name, total, previous: sum("previous", list), percent: sum("percent", list), hue, parts: list, from, to: end };
  };
  const slices = shown.map((p) => slice(p.id ?? "none", p.name, hues.get(p)!, [p]));
  if (rest.length) slices.push(slice("rest", tr("Otras ({length})", { length: rest.length }), null, rest));
  return slices;
}

/** The outline of a slice in a circle of radius 1, clockwise from the top. */
export function slicePath({ from, to }: Pick<Slice, "from" | "to">): string {
  const at = (f: number) => `${Math.sin(f * 2 * Math.PI).toFixed(5)} ${(-Math.cos(f * 2 * Math.PI)).toFixed(5)}`;
  if (to - from > 0.99999) return "M0 -1A1 1 0 1 1 0 1A1 1 0 1 1 0 -1Z";
  return `M0 0L${at(from)}A1 1 0 ${to - from > 0.5 ? 1 : 0} 1 ${at(to)}Z`;
}

/** How thick the ring is, and how far apart its pieces are, in a circle of radius 1. */
const RING = { width: 0.34, radius: 0.83, gap: 0.045 };

/** What the smallest slice takes of the ring: with less, several together would cover each other. */
const LEAST = 0.02;

/** The same slices with room for the small ones, which the large ones give up. */
export function spread(slices: Slice[]): Slice[] {
  const extra = (s: Slice) => Math.max(0, s.to - s.from - LEAST);
  const rate = (1 - slices.length * LEAST) / slices.reduce((sum, s) => sum + extra(s), 0);
  let to = 0;
  return slices.map((s) => ({ ...s, from: to, to: (to += LEAST + extra(s) * rate) }));
}

/** A slice as a piece of a ring with round ends, which are part of it. If it is very small, it is a smaller dot. */
export function ringOf({ from, to }: Pick<Slice, "from" | "to">, alone = false): { path: string; width: number } {
  const { radius, gap } = RING;
  if (alone) return { path: `M0 ${-radius}A${radius} ${radius} 0 1 1 0 ${radius}A${radius} ${radius} 0 1 1 0 ${-radius}Z`, width: RING.width };
  const around = 2 * Math.PI * radius;
  const room = (to - from) * around - gap;
  const width = Math.min(RING.width, Math.max(0.05, room));
  const middle = (from + to) / 2;
  const half = Math.max(0.0005, (room - width) / 2) / around;
  const at = (f: number) => `${(Math.sin(f * 2 * Math.PI) * radius).toFixed(5)} ${(-Math.cos(f * 2 * Math.PI) * radius).toFixed(5)}`;
  return { path: `M${at(middle - half)}A${radius} ${radius} 0 ${half > 0.25 ? 1 : 0} 1 ${at(middle + half)}`, width };
}

/** A slice as a piece of a thinner ring, cut straight. */
export function arcOf({ from, to }: Pick<Slice, "from" | "to">, radius: number, alone = false): string {
  if (alone) return `M0 ${-radius}A${radius} ${radius} 0 1 1 0 ${radius}A${radius} ${radius} 0 1 1 0 ${-radius}Z`;
  const gap = RING.gap / (2 * Math.PI * radius);
  const [start, end] = [from + gap / 2, Math.max(from + gap / 2 + 0.002, to - gap / 2)];
  const at = (f: number) => `${(Math.sin(f * 2 * Math.PI) * radius).toFixed(5)} ${(-Math.cos(f * 2 * Math.PI) * radius).toFixed(5)}`;
  return `M${at(start)}A${radius} ${radius} 0 ${end - start > 0.5 ? 1 : 0} 1 ${at(end)}`;
}

/** In dots: how many fit in each ring. */
export const DOTS = 48;

/** Of which slice is each dot. The smallest one also has its own. */
export function dotsOf(slices: Slice[]): Slice[] {
  const owners = Array.from({ length: DOTS }, (_, i) => slices.find((s) => (i + 0.5) / DOTS < s.to) ?? slices.at(-1)!);
  // From the last one, so that several small ones together stay in order.
  for (const s of slices.toReversed()) {
    if (owners.includes(s)) continue;
    let at = Math.min(DOTS - 1, Math.floor(((s.from + s.to) / 2) * DOTS));
    while (at > 0 && owners.indexOf(owners[at]!) === owners.lastIndexOf(owners[at]!)) at--;
    owners[at] = s;
  }
  return owners;
}

/** With few colors, categories are also told apart by the shape of their dots. */
const DOT_LOOKS = ["solid", "solid", "ring", "solid", "ring", "ring", "small", "small"] as const;
export const dotOf = (hue: number | null) => (hue === null ? "small" : DOT_LOOKS[hue]!);

/** The category seen from inside, in the address: `COP.juegos`. */
export interface Inside {
  currency: Currency;
  id: string;
}

export function readInside(search: string): Inside | null {
  const m = /^([A-Z]{3})\.(.+)$/.exec(new URLSearchParams(search).get("dentro") ?? "");
  return m && { currency: m[1] as Currency, id: m[2]! };
}

/** Another address with the same category open, or with none. */
export function withInside(path: string, inside: Inside | null): string {
  const [base, search] = path.split("?") as [string, string?];
  const q = new URLSearchParams(search);
  q.delete("dentro");
  if (inside) q.set("dentro", `${inside.currency}.${inside.id}`);
  return q.size ? `${base}?${q}` : base;
}
