import { type Copy, copiesIn, KEYRING } from "./names.ts";
import { type Folder, type Mine, type Result, Sync, type Vault } from "./sync.ts";

/** What a device keeps to not ask for the phrase every time. `hasShared`: its keyring was already in Drive. */
export type Membership = { device: string; isFirst: boolean; key: Uint8Array; keyring: Uint8Array; hasShared?: true };

export interface Lock {
  create(phrase: string): { key: Uint8Array; keyring: Uint8Array; code: string };
  unlock(keyring: Uint8Array, phrase: string): Uint8Array;
  recover(keyring: Uint8Array, code: string): Uint8Array;
  vault(key: Uint8Array): Vault;
}

/** The Keel of this device, before and after it shares. */
export interface Home {
  /** The name that its data carries. It has none after putting a copy back. */
  device(): Promise<string | undefined>;
  /** Starts noting what it writes. With `replaced`, what there is stays as the copy from before. */
  follow(device: string, replaced: boolean): Promise<void>;
  /** From here on it shares nothing. What there is stays. */
  leave(): Promise<void>;
  mine(device: string, isFirst: boolean): Mine;
}

export interface Memory {
  load(): Promise<Membership | undefined>;
  save(m: Membership): Promise<void>;
}

/** `new`: nobody shares there yet. `locked`: the phrase is missing. `open`: this device already shares. */
export type State = "new" | "locked" | "open";

const same = (a: Uint8Array, b: Uint8Array) => a.length === b.length && a.every((x, i) => x === b[i]);

/** The way of a device from being alone to sharing. */
export class Sharing {
  private sync: Sync | undefined;
  /** Closed with a phrase but still without uploading anything: the person has not kept the code. */
  private made: ReturnType<Lock["create"]> | undefined;

  private readonly home: Home;
  private readonly memory: Memory;
  private readonly lock: Lock;
  private readonly newName: () => string;

  constructor(home: Home, memory: Memory, lock: Lock, newName: () => string = () => crypto.randomUUID()) {
    this.home = home;
    this.memory = memory;
    this.lock = lock;
    this.newName = newName;
  }

  /** The membership, only if the data of this device is still the one that shares. */
  private async member() {
    const m = await this.memory.load();
    return m && (await this.home.device()) === m.device ? m : undefined;
  }

  async state(folder: Folder): Promise<State> {
    if (await this.member()) return "open";
    return (await folder.names()).includes(KEYRING) ? "locked" : "new";
  }

  isMember = async () => (await this.member()) !== undefined;

  /** The recovery code. Nothing is uploaded until `begin`. */
  close(phrase: string) {
    this.made = this.lock.create(phrase);
    return this.made.code;
  }

  /** The person already kept the code: this device is the first one. */
  async begin() {
    if (!this.made) throw new Error("without a phrase");
    const { key, keyring } = this.made;
    await this.belong({ device: this.newName(), isFirst: true, key, keyring }, false);
    this.made = undefined;
  }

  /** Another device already shares: what there was in this one is replaced by it. */
  async enter(folder: Folder, how: { phrase: string } | { code: string }) {
    if (!(await folder.names()).includes(KEYRING)) throw new Error("new");
    const keyring = await folder.read(KEYRING);
    const key = "phrase" in how ? this.lock.unlock(keyring, how.phrase) : this.lock.recover(keyring, how.code);
    await this.belong({ device: this.newName(), isFirst: false, key, keyring, hasShared: true }, true);
  }

  /** First written down and then followed: if it is cut in between, the names differ and it is as if it had not begun. */
  private async belong(m: Membership, replaced: boolean) {
    await this.memory.save(m);
    await this.home.follow(m.device, replaced);
    this.sync = undefined;
  }

  async run(folder: Folder): Promise<Result> {
    const m = await this.member();
    if (!m) throw new Error("alone");
    await this.checkKeyring(folder, m);
    this.sync ??= new Sync(this.home.mine(m.device, m.isFirst), folder, this.lock.vault(m.key));
    return this.sync.run();
  }

  /** What this device can open of what was left there. */
  async copies(folder: Folder): Promise<Copy[]> {
    return copiesIn(await folder.names());
  }

  async openCopy(folder: Folder, name: string) {
    const m = await this.member();
    if (!m) throw new Error("alone");
    await folder.names();
    return this.lock.vault(m.key).open(name, await folder.read(name));
  }

  /** This device goes on alone, with what it has. */
  async leave() {
    await this.home.leave();
    this.sync = undefined;
  }

  /** Nobody can bring it back. The keyring goes first: without it the other devices stop, instead of doing half again. */
  async erase(folder: Folder) {
    await folder.names();
    await folder.remove(KEYRING);
    await clear(folder);
    if (await this.member()) await this.leave();
  }

  /**
   * Two devices may begin at the same time: the first keyring is the good one, and the other device has to enter with it.
   * If the one with which it shared is not there, someone erased everything: uploading it again would undo that.
   */
  private async checkKeyring(folder: Folder, m: Membership) {
    if (!(await folder.names()).includes(KEYRING)) {
      if (m.hasShared) throw new Error("erased");
      // Without a keyring nobody can open them: they were left by an erasure that was cut.
      await clear(folder);
      await folder.add(KEYRING, m.keyring);
      await folder.names();
    }
    if (!same(await folder.read(KEYRING), m.keyring)) throw new Error("taken");
    if (!m.hasShared) await this.memory.save({ ...m, hasShared: true });
  }
}

async function clear(folder: Folder) {
  for (const name of await folder.names()) if (name !== KEYRING) await folder.remove(name);
}
