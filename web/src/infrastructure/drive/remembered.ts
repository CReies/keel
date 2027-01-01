import { copyOf, KEYRING } from "./names.ts";
import type { Folder } from "./sync.ts";

/** What this device keeps of Drive, as it comes: sealed. */
export interface Shelf {
  names(): Promise<string[]>;
  get(name: string): Promise<Uint8Array | undefined>;
  put(name: string, bytes: Uint8Array): Promise<void>;
  remove(names: string[]): Promise<void>;
}

/** The files do not change: one that was already downloaded is not asked for again when Keel is opened another day. */
export class Remembered implements Folder {
  private readonly folder: Folder;
  private readonly shelf: Shelf;

  constructor(folder: Folder, shelf: Shelf) {
    this.folder = folder;
    this.shelf = shelf;
  }

  async names() {
    const names = await this.folder.names();
    const there = new Set(names);
    await quietly(async () => this.shelf.remove((await this.shelf.names()).filter((n) => !there.has(n))));
    return names;
  }

  async read(name: string) {
    // The only one that may be another with the same name: someone erased everything and began again.
    if (name === KEYRING) return this.folder.read(name);
    const known = await quietly(() => this.shelf.get(name));
    if (known) return known;
    const bytes = await this.folder.read(name);
    await this.keep(name, bytes);
    return bytes;
  }

  async add(name: string, bytes: Uint8Array) {
    await this.folder.add(name, bytes);
    // Its own changes are never read again. A copy is where the next time starts from.
    if (copyOf(name)) await this.keep(name, bytes);
  }

  async remove(name: string) {
    await this.folder.remove(name);
    await this.forget(name);
  }

  forget = async (name: string) => void (await quietly(() => this.shelf.remove([name])));

  /** Of the copies, that are big, only one. */
  private keep = (name: string, bytes: Uint8Array) =>
    quietly(async () => {
      if (copyOf(name)) await this.shelf.remove((await this.shelf.names()).filter((n) => copyOf(n)));
      await this.shelf.put(name, bytes);
    });
}

/** Without space for it, it is downloaded again: it is not a reason to stop. */
const quietly = <T>(f: () => Promise<T>) => f().catch(() => undefined);
