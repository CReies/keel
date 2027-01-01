import { describe, expect, it } from "vitest";
import { KEYRING } from "./names.ts";
import { type Home, type Lock, type Membership, Sharing } from "./sharing.ts";
import type { Folder } from "./sync.ts";

const bytes = (t: string) => new TextEncoder().encode(t);
const text = (b: Uint8Array) => new TextDecoder().decode(b);

/** Several files may have the same name, as in Drive: the first one is the one that is read. */
class Shelf implements Folder {
  files: [string, Uint8Array][] = [];
  names = async () => [...new Set(this.files.map(([n]) => n))];
  read = async (n: string) => this.files.find(([name]) => name === n)![1];
  add = async (n: string, b: Uint8Array) => void this.files.push([n, b]);
  remove = async (n: string) => void (this.files = this.files.filter(([name]) => name !== n));
}

/** The keyring says the phrase out loud, which is enough here. */
const lock: Lock = {
  create: (phrase) => ({ key: bytes(`key of ${phrase}`), keyring: bytes(phrase), code: `code of ${phrase}` }),
  unlock(keyring, phrase) {
    if (text(keyring) !== phrase) throw new Error("wrong");
    return bytes(`key of ${phrase}`);
  },
  recover(keyring, code) {
    if (code !== `code of ${text(keyring)}`) throw new Error("wrong");
    return bytes(`key of ${text(keyring)}`);
  },
  vault: () => ({ seal: async (_, b) => b, open: async (_, b) => b }),
};

function device(name: string) {
  const at = { name: undefined as string | undefined, replaced: false, saved: undefined as Membership | undefined, joined: 0 };
  const join = async () => {
    at.joined++;
    return 0;
  };
  const home: Home = {
    device: async () => at.name,
    async follow(d, replaced) {
      Object.assign(at, { name: d, replaced });
    },
    leave: async () => void (at.name = undefined),
    mine: (d, isFirst) => ({ device: d, isFirst, wrote: async () => [], copy: async () => bytes("all"), join }),
  };
  const memory = { load: async () => at.saved, save: async (m: Membership) => void (at.saved = m) };
  return { at, sharing: new Sharing(home, memory, lock, () => name) };
}

describe("sharing", () => {
  it("uploads nothing until the person has the code", async () => {
    const [shelf, a] = [new Shelf(), device("a")];
    expect(await a.sharing.state(shelf)).toBe("new");
    expect(a.sharing.close("gatos")).toBe("code of gatos");
    expect([shelf.files.length, a.at.name, a.at.saved]).toEqual([0, undefined, undefined]);
    await expect(a.sharing.run(shelf)).rejects.toThrow("alone");
    await a.sharing.begin();
    await a.sharing.run(shelf);
    expect(await a.sharing.state(shelf)).toBe("open");
    // What it had is still there: nothing replaces the first one.
    expect(a.at.replaced).toBe(false);
  });

  it("lets another device in with the phrase or with the code, and keeps what it had", async () => {
    const [shelf, a, b, c] = [new Shelf(), device("a"), device("b"), device("c")];
    a.sharing.close("gatos");
    await a.sharing.begin();
    await a.sharing.run(shelf);
    expect(await b.sharing.state(shelf)).toBe("locked");
    await expect(b.sharing.enter(shelf, { phrase: "perros" })).rejects.toThrow("wrong");
    expect([b.at.name, b.at.saved]).toEqual([undefined, undefined]);
    await b.sharing.enter(shelf, { phrase: "gatos" });
    await c.sharing.enter(shelf, { code: "code of gatos" });
    await b.sharing.run(shelf);
    expect([b.at.replaced, b.at.joined]).toEqual([true, 1]);
    expect(text(c.at.saved!.key)).toBe("key of gatos");
  });

  it("only takes the first keyring when two begin at once", async () => {
    const [shelf, a, b] = [new Shelf(), device("a"), device("b")];
    for (const [d, phrase] of [[a, "gatos"], [b, "perros"]] as const) {
      d.sharing.close(phrase);
      await d.sharing.begin();
    }
    await a.sharing.run(shelf);
    const files = shelf.files.length;
    await expect(b.sharing.run(shelf)).rejects.toThrow("taken");
    expect(shelf.files.length).toBe(files);
    expect(text(await shelf.read(KEYRING))).toBe("gatos");
    // It can still enter with the phrase of the other one.
    await b.sharing.enter(shelf, { phrase: "gatos" });
    await b.sharing.run(shelf);
  });

  it("stops when the data of the device is another one", async () => {
    const [shelf, a] = [new Shelf(), device("a")];
    a.sharing.close("gatos");
    await a.sharing.begin();
    await a.sharing.run(shelf);
    // As after putting a copy back.
    a.at.name = undefined;
    expect(await a.sharing.isMember()).toBe(false);
    await expect(a.sharing.run(shelf)).rejects.toThrow("alone");
    expect(await a.sharing.state(shelf)).toBe("locked");
  });

  it("erases everything, and the others stop without uploading it again", async () => {
    const [shelf, a, b] = [new Shelf(), device("a"), device("b")];
    a.sharing.close("gatos");
    await a.sharing.begin();
    await a.sharing.run(shelf);
    await b.sharing.enter(shelf, { phrase: "gatos" });
    await b.sharing.run(shelf);
    await b.sharing.erase(shelf);
    expect([shelf.files, b.at.name]).toEqual([[], undefined]);
    await expect(a.sharing.run(shelf)).rejects.toThrow("erased");
    expect(shelf.files).toEqual([]);
    // Its data stays, and it may begin again.
    await a.sharing.leave();
    expect(await a.sharing.state(shelf)).toBe("new");
  });

  it("begins clean after an erasure that was cut", async () => {
    const [shelf, a] = [new Shelf(), device("a")];
    await shelf.add("copy_000000900_000000000000001_old", bytes("old"));
    a.sharing.close("gatos");
    await a.sharing.begin();
    await a.sharing.run(shelf);
    expect((await shelf.names()).some((n) => n.endsWith("_old"))).toBe(false);
  });

  it("stops if someone began again with another phrase", async () => {
    const [shelf, a, b] = [new Shelf(), device("a"), device("b")];
    a.sharing.close("gatos");
    await a.sharing.begin();
    await a.sharing.run(shelf);
    await b.sharing.enter(shelf, { phrase: "gatos" });
    await a.sharing.erase(shelf);
    a.sharing.close("perros");
    await a.sharing.begin();
    await a.sharing.run(shelf);
    await expect(b.sharing.run(shelf)).rejects.toThrow("taken");
  });

  it("opens a copy of those that are kept", async () => {
    const [shelf, a] = [new Shelf(), device("a")];
    a.sharing.close("gatos");
    await a.sharing.begin();
    await a.sharing.run(shelf);
    const [copy] = await a.sharing.copies(shelf);
    expect(text(await a.sharing.openCopy(shelf, copy!.name))).toBe("all");
  });
});
