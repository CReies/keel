import { describe, expect, it } from "vitest";
import { batchName, bestCopy, copyName, spareCopies, whole } from "./names.ts";
import { join, split } from "./pack.ts";
import { type Folder, type Mine, Sync, type Vault } from "./sync.ts";

const bytes = (t: string) => new TextEncoder().encode(t);
const text = (b: Uint8Array) => new TextDecoder().decode(b);

/** Fails when the test says so, before or after saving it: Drive does both. */
class Shelf implements Folder {
  files = new Map<string, Uint8Array>();
  breaks: "before" | "after" | undefined;
  hidden = "";
  names = async () => [...this.files.keys()].filter((n) => n !== this.hidden);
  read = async (n: string) => this.files.get(n)!;
  remove = async (n: string) => void this.files.delete(n);
  async add(n: string, b: Uint8Array) {
    const how = this.breaks;
    this.breaks = undefined;
    if (how === "before") throw new Error("cut");
    this.files.set(n, b);
    if (how === "after") throw new Error("cut");
  }
}

/** The name goes inside, to see that each one is opened with its own. */
const vault: Vault = {
  seal: async (n, b) => join([bytes(n), b]),
  open: async (n, b) => {
    const [name, inside] = split(b);
    if (text(name!) !== n) throw new Error("wrong");
    return inside!;
  },
};

/** A Keel that only has a set of words. */
class Words implements Mine {
  own: string[] = [];
  all = new Set<string>();
  joins = 0;
  device: string;
  isFirst: boolean;
  constructor(device: string) {
    this.device = device;
    this.isFirst = device === "a";
  }
  write(w: string) {
    this.own.push(w);
    this.all.add(w);
  }
  wrote = async (after: number) => this.own.slice(after).map(bytes);
  async join(copy: Uint8Array, others: Uint8Array[]) {
    this.joins++;
    const before = text(copy).split("|").filter(Boolean);
    this.all = new Set([...before, ...others.map(text), ...this.own]);
    return 0;
  }
  copy = async (last: number) => (this.own.length === last ? bytes([...this.all].join("|")) : undefined);
}

const sorted = (w: Words) => [...w.all].toSorted();

describe("the files", () => {
  it("are used up to the first hole, and once if they are twice", () => {
    const names = [batchName("a", 1, 3), batchName("a", 1, 5), batchName("a", 6, 6), batchName("a", 8, 9), batchName("b", 2, 2), "other"];
    const found = whole(names);
    expect(found.get("a")!.map((b) => [b.first, b.last])).toEqual([[1, 5], [6, 6]]);
    expect(found.has("b")).toBe(false);
  });

  it("keep the last copies, and the last one of each month", () => {
    const on = (day: string, seen: number) => copyName(seen, Date.parse(`${day}T12:00:00Z`), "a");
    const january = [on("2027-01-05", 200), on("2027-01-20", 400)];
    const march = ["01", "02", "03", "04", "05", "06"].map((d, i) => on(`2027-03-${d}`, 600 + i * 200));
    const names = [...january, ...march, "keyring", batchName("a", 1, 1600)];
    expect(spareCopies(names).toSorted()).toEqual([january[0], march[0]]);
    expect(spareCopies(names.toReversed()).toSorted()).toEqual([january[0], march[0]]);
    expect(spareCopies(names)).not.toContain(bestCopy(names));
  });

  it("give every device the same copy", () => {
    const names = [copyName(9, 5, "a"), copyName(200, 1, "b"), copyName(200, 1, "c"), copyName(10, 9, "a")];
    expect(bestCopy(names)).toBe(copyName(200, 1, "c"));
    expect(bestCopy(names.toReversed())).toBe(copyName(200, 1, "c"));
  });

  it("that were cut are not taken for whole", () => {
    const file = join([bytes("one"), bytes(""), bytes("three")]);
    expect(split(file).map(text)).toEqual(["one", "", "three"]);
    expect(() => split(file.slice(0, -1))).toThrow("damaged");
  });
});

describe("the synchronization", () => {
  const two = () => {
    const shelf = new Shelf();
    const [a, b] = [new Words("a"), new Words("b")];
    return { shelf, a, b, ofA: new Sync(a, shelf, vault, () => 1), ofB: new Sync(b, shelf, vault, () => 2) };
  };

  it("brings to each one what the other wrote", async () => {
    const { a, b, ofA, ofB } = two();
    a.write("rent");
    a.write("food");
    expect((await ofA.run()).sent).toBe(2);
    b.write("bus");
    await ofB.run();
    await ofA.run();
    expect(sorted(a)).toEqual(["bus", "food", "rent"]);
    expect(sorted(b)).toEqual(sorted(a));
  });

  it("keeps what there was before sharing, and gives it to the others", async () => {
    const { a, b, ofA, ofB } = two();
    a.all.add("from before");
    await ofA.run();
    a.write("rent");
    await ofA.run();
    await ofB.run();
    expect(sorted(a)).toEqual(["from before", "rent"]);
    expect(sorted(b)).toEqual(sorted(a));
  });

  it("changes nothing in a device that arrives before the first copy", async () => {
    const { shelf, b, ofB } = two();
    b.all.add("from before");
    expect(await ofB.run()).toEqual({ sent: 0, received: false, waiting: true });
    expect(sorted(b)).toEqual(["from before"]);
    expect(shelf.files.size).toBe(0);
  });

  it("does nothing again when there is nothing new", async () => {
    const { shelf, a, ofA } = two();
    a.write("rent");
    await ofA.run();
    await ofA.run();
    const [files, joins] = [shelf.files.size, a.joins];
    expect(await ofA.run()).toEqual({ sent: 0, received: false });
    expect([shelf.files.size, a.joins]).toEqual([files, joins]);
  });

  it.each(["before", "after"] as const)("goes on after an upload cut %s it was saved", async (how) => {
    const { shelf, a, b, ofA, ofB } = two();
    await ofA.run();
    a.write("rent");
    shelf.breaks = how;
    await expect(ofA.run()).rejects.toThrow("cut");
    a.write("food");
    await ofA.run();
    await ofB.run();
    expect(sorted(b)).toEqual(["food", "rent"]);
  });

  it("does not lose or repeat what the list of Drive does not show yet", async () => {
    const { shelf, a, b, ofA, ofB } = two();
    a.write("rent");
    await ofA.run();
    shelf.hidden = batchName("a", 1, 1);
    a.write("food");
    await ofA.run();
    shelf.hidden = "";
    await ofB.run();
    expect(sorted(b)).toEqual(["food", "rent"]);
  });

  it("does not leave a copy that lacks what was just written", async () => {
    const { shelf, a, ofA } = two();
    a.write("rent");
    const add = shelf.add.bind(shelf);
    shelf.add = async (n, b) => {
      await add(n, b);
      if (n.startsWith("changes")) a.write("food");
    };
    await ofA.run();
    expect(bestCopy([...shelf.files.keys()])).toBeUndefined();
  });

  it("brings its own changes from Drive when the copy lacks them and here they are no longer whole", async () => {
    const { a, ofA, b, ofB } = two();
    a.write("rent");
    await ofA.run();
    await ofB.run();
    b.write("food");
    await ofB.run();
    const join = a.join.bind(a);
    const asked: string[][] = [];
    a.join = async (copy, others) => {
      asked.push(others.map(text));
      if (asked.length === 1) throw new Error("sent");
      return join(copy, others);
    };
    await ofA.run();
    expect(asked).toEqual([["food"], ["food", "rent"]]);
    expect(sorted(a)).toEqual(["food", "rent"]);
  });

  it("removes the old copies, and goes on if Drive does not let it", async () => {
    for (const isRefused of [false, true]) {
      const [shelf, a] = [new Shelf(), new Words("a")];
      if (isRefused) shelf.remove = () => Promise.reject(new Error("busy"));
      let now = 0;
      const sync = new Sync(a, shelf, vault, () => ++now);
      for (let i = 0; i < 8; i++) {
        for (let w = 0; w < 200; w++) a.write(`${i} ${w}`);
        await sync.run();
      }
      const copies = [...shelf.files.keys()].filter((n) => n.startsWith("copy_"));
      expect(copies.length).toBe(isRefused ? 8 : 5);
      const late = new Words("b");
      await new Sync(late, shelf, vault).run();
      expect(sorted(late)).toEqual(sorted(a));
    }
  });

  it("leaves another copy when there are many changes, and a new device starts from it", async () => {
    const { shelf, a, b, ofA, ofB } = two();
    a.write("w0");
    await ofA.run();
    for (let i = 1; i <= 200; i++) a.write(`w${i}`);
    await ofA.run();
    expect(bestCopy([...shelf.files.keys()])).toBe(copyName(201, 1, "a"));
    await ofB.run();
    expect(b.all.size).toBe(201);
  });
});
