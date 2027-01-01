import { describe, expect, it } from "vitest";
import { batchName, copyName, KEYRING } from "./names.ts";
import { Remembered, type Shelf } from "./remembered.ts";
import type { Folder } from "./sync.ts";

const bytes = (t: string) => new TextEncoder().encode(t);
const [first, second] = [copyName(1, 1, "a"), copyName(200, 2, "a")];
const batch = batchName("b", 1, 3);

class Drive implements Folder {
  files = new Map<string, Uint8Array>();
  asked: string[] = [];
  names = async () => [...this.files.keys()];
  add = async (n: string, b: Uint8Array) => void this.files.set(n, b);
  remove = async (n: string) => void this.files.delete(n);
  async read(n: string) {
    this.asked.push(n);
    return this.files.get(n)!;
  }
}

class Kept implements Shelf {
  files = new Map<string, Uint8Array>();
  names = async () => [...this.files.keys()];
  get = async (n: string) => this.files.get(n);
  put = async (n: string, b: Uint8Array) => void this.files.set(n, b);
  remove = async (names: string[]) => void names.forEach((n) => this.files.delete(n));
}

describe("remembered files", () => {
  it("are downloaded once, also after opening Keel again", async () => {
    const [drive, kept] = [new Drive(), new Kept()];
    drive.files.set(batch, bytes("changes"));
    for (let i = 0; i < 2; i++) expect(await new Remembered(drive, kept).read(batch)).toEqual(bytes("changes"));
    expect(drive.asked).toEqual([batch]);
  });

  it("do not include the keyring, that may be another one", async () => {
    const [drive, kept] = [new Drive(), new Kept()];
    const folder = new Remembered(drive, kept);
    drive.files.set(KEYRING, bytes("one"));
    await folder.read(KEYRING);
    drive.files.set(KEYRING, bytes("another"));
    expect(await folder.read(KEYRING)).toEqual(bytes("another"));
  });

  it("are only one copy, and none that Drive no longer has", async () => {
    const [drive, kept] = [new Drive(), new Kept()];
    const folder = new Remembered(drive, kept);
    drive.files.set(batch, bytes("changes"));
    await folder.read(batch);
    await folder.add(first, bytes("first"));
    await folder.add(second, bytes("second"));
    expect([...kept.files.keys()]).toEqual([batch, second]);
    drive.files.clear();
    await folder.names();
    expect(kept.files.size).toBe(0);
  });

  it("are asked for again if they did not open", async () => {
    const [drive, kept] = [new Drive(), new Kept()];
    const folder = new Remembered(drive, kept);
    drive.files.set(batch, bytes("chan"));
    await folder.read(batch);
    drive.files.set(batch, bytes("changes"));
    await folder.forget(batch);
    expect(await folder.read(batch)).toEqual(bytes("changes"));
  });

  it("are not needed to go on", async () => {
    const [drive, kept] = [new Drive(), new Kept()];
    const full = async () => {
      throw new Error("no space");
    };
    Object.assign(kept, { names: full, get: full, put: full, remove: full });
    const folder = new Remembered(drive, kept);
    await folder.add(first, bytes("first"));
    expect(await folder.names()).toEqual([first]);
    expect(await folder.read(first)).toEqual(bytes("first"));
  });
});
