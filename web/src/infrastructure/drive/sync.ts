import { batchName, bestCopy, changesIn, copyName, copyOf, spareCopies, whole } from "./names.ts";
import { join, split } from "./pack.ts";

/** Where all the devices leave their files. Nothing in it is ever changed, only removed. */
export interface Folder {
  names(): Promise<string[]>;
  read(name: string): Promise<Uint8Array>;
  add(name: string, bytes: Uint8Array): Promise<void>;
  /** All those with that name. */
  remove(name: string): Promise<void>;
  /** What it read did not open: the next time it asks for it again. */
  forget?(name: string): Promise<void>;
}

/** The Keel of this device. */
export interface Mine {
  device: string;
  /** The one that made the folder: what the others start from is what it had. */
  isFirst: boolean;
  /** What it wrote after that number, in order. */
  wrote(after: number): Promise<Uint8Array[]>;
  /** Leaves the result of doing the changes of everyone. How many could not be done. It fails with `sent` if it also needs its own. */
  join(copy: Uint8Array, others: Uint8Array[]): Promise<number>;
  /** Everything, only if nothing was written after that number. */
  copy(lastWritten: number): Promise<Uint8Array | undefined>;
}

export interface Vault {
  seal(name: string, bytes: Uint8Array): Promise<Uint8Array>;
  open(name: string, bytes: Uint8Array): Promise<Uint8Array>;
}

/** So that a new device does not have to do again more than these. */
const COPY_EVERY = 200;
/** What fits in a file: many small ones take long, and a big one starts over if it is cut. */
const MOST = 2_000_000;

/** `waiting` when the first device has not left yet what the others start from. */
export type Result = { sent: number; received: boolean; refused?: number; waiting?: true };

/** Uploads what this device wrote and brings what the others did. Cut at any point, the next time it goes on. */
export class Sync {
  /** What was already read. The files do not change. */
  private readonly read = new Map<string, Uint8Array>();
  /** The files with which it last ended up the same as the others. */
  private joined = "";

  private readonly mine: Mine;
  private readonly folder: Folder;
  private readonly vault: Vault;
  private readonly now: () => number;

  constructor(mine: Mine, folder: Folder, vault: Vault, now: () => number = Date.now) {
    this.mine = mine;
    this.folder = folder;
    this.vault = vault;
    this.now = now;
  }

  async run(): Promise<Result> {
    const names = await this.folder.names();
    const hasCopy = bestCopy(names) !== undefined;
    if (!hasCopy && !this.mine.isFirst) return { sent: 0, received: false, waiting: true };
    const sent = await this.send(names);
    const all = whole(names);
    // What there was before sharing is in no change: without a copy, doing them again would lose it.
    if (!hasCopy) await this.leaveCopy(names, undefined, all);
    const best = bestCopy(names);
    if (!best) return { sent, received: false };
    const others = [...all].filter(([d]) => d !== this.mine.device).flatMap(([, l]) => l.map((b) => b.name));
    // What it wrote is already in it: only what comes from outside makes it start again.
    const wanted = JSON.stringify([best, others.toSorted()]);
    let refused: number | undefined;
    const received = wanted !== this.joined;
    if (received) {
      const changes = await this.openAll(others);
      const join = (all: Uint8Array[]) => this.open(best).then((copy) => this.mine.join(copy, all.flatMap(split)));
      refused = await join(changes).catch(async (e: unknown) => {
        if (!(e instanceof Error && e.message === "sent")) throw e;
        const own = (all.get(this.mine.device) ?? []).map((b) => b.name);
        return join([...changes, ...(await this.openAll(own))]);
      });
      this.joined = wanted;
    }
    await this.leaveCopy(names, best, all);
    return { sent, received, ...(refused !== undefined && { refused }) };
  }

  /** In order and one after another, so that a hole can only be one that is on its way. */
  private async send(names: string[]) {
    let last = whole(names).get(this.mine.device)?.at(-1)?.last ?? 0;
    const start = last;
    let left = await this.mine.wrote(last);
    while (left.length) {
      let size = 0;
      // At least one, however big it is.
      const cut = left.findIndex((c, i) => (size += c.length) > MOST && i > 0);
      const some = cut < 0 ? left : left.slice(0, cut);
      const name = batchName(this.mine.device, last + 1, last + some.length);
      await this.folder.add(name, await this.vault.seal(name, join(some)));
      names.push(name);
      last += some.length;
      left = left.slice(some.length);
    }
    return last - start;
  }

  /** It has to have everything that its name says: if something was written in the meantime, it waits for the next time. */
  private async leaveCopy(names: string[], best: string | undefined, all: ReturnType<typeof whole>) {
    const seen = changesIn(all);
    if (best && seen - copyOf(best)!.seen < COPY_EVERY) return;
    const bytes = await this.mine.copy(all.get(this.mine.device)?.at(-1)?.last ?? 0);
    if (!bytes) return;
    const name = copyName(seen, this.now(), this.mine.device);
    await this.folder.add(name, await this.vault.seal(name, bytes));
    names.push(name);
    // If it is not possible now, the next copy does it.
    for (const old of spareCopies(names)) await this.folder.remove(old).catch(() => {});
  }

  private async open(name: string) {
    const known = this.read.get(name);
    if (known) return known;
    const bytes = await this.vault.open(name, await this.folder.read(name)).catch(async (e: unknown) => {
      await this.folder.forget?.(name);
      throw e;
    });
    this.read.set(name, bytes);
    return bytes;
  }

  /** A few at a time: Drive refuses whoever asks for too many. */
  private async openAll(names: string[]) {
    const opened: Uint8Array[] = [];
    for (let i = 0; i < names.length; i += 6) opened.push(...(await Promise.all(names.slice(i, i + 6).map((n) => this.open(n)))));
    return opened;
  }
}
