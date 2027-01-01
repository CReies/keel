/** The files of a person in Drive. Each one says in its name what it carries, because the rest is sealed. None is ever changed: the old copies are only removed. */

const pad = (n: number, size = 9) => String(n).padStart(size, "0");

/** The changes of a device, from one number to another. */
export type Batch = { name: string; device: string; first: number; last: number };
/** Everything as it was with that many changes seen. */
export type Copy = { name: string; seen: number; at: number };

export const KEYRING = "keyring";
export const batchName = (device: string, first: number, last: number) => `changes_${device}_${pad(first)}_${pad(last)}`;
export const copyName = (seen: number, at: number, device: string) => `copy_${pad(seen)}_${pad(at, 15)}_${device}`;

export function batchOf(name: string): Batch | undefined {
  const m = /^changes_([\w-]+)_(\d{9})_(\d{9})$/.exec(name);
  return m ? { name, device: m[1]!, first: Number(m[2]), last: Number(m[3]) } : undefined;
}

export function copyOf(name: string): Copy | undefined {
  const m = /^copy_(\d{9})_(\d{15})_[\w-]+$/.exec(name);
  return m ? { name, seen: Number(m[1]), at: Number(m[2]) } : undefined;
}

/** The one from which every device starts: that is why the same names have to give the same one. */
export const bestCopy = (names: string[]) =>
  names.filter((n) => copyOf(n)).toSorted().at(-1);

/**
 * What can be used of each device: from its first change, without holes. What comes after a hole waits for it to arrive.
 * An upload whose answer was lost may be there twice, the second time with more.
 */
export function whole(names: string[]): Map<string, Batch[]> {
  const batches = names.flatMap((n) => batchOf(n) ?? []).toSorted((a, b) => a.first - b.first || b.last - a.last);
  const byDevice = new Map<string, Batch[]>();
  for (const b of batches) {
    const mine = byDevice.get(b.device) ?? [];
    const last = mine.at(-1)?.last ?? 0;
    if (b.first <= last + 1 && b.last > last) byDevice.set(b.device, [...mine, b]);
  }
  return byDevice;
}

/** The copies that can be brought back, the newest first. */
export const copiesIn = (names: string[]) => names.flatMap((n) => copyOf(n) ?? []).toSorted((a, b) => b.at - a.at);

const monthOf = (c: Copy) => new Date(c.at).toISOString().slice(0, 7);

/**
 * The copies that take up space for nothing. The last ones stay, and also the last one of each month, to go back further.
 * The one from which the devices start is always among the last ones.
 */
export function spareCopies(names: string[], most = 5) {
  const copies = names.flatMap((n) => copyOf(n) ?? []).toSorted((a, b) => (a.name < b.name ? 1 : -1));
  const months = new Set<string>();
  return copies.flatMap((c, i) => {
    const isFirst = !months.has(monthOf(c));
    months.add(monthOf(c));
    return isFirst || i < most ? [] : [c.name];
  });
}

/** How many changes there are in them. */
export const changesIn = (all: Map<string, Batch[]>) => [...all.values()].reduce((n, l) => n + (l.at(-1)?.last ?? 0), 0);
