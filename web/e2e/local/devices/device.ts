import type { Browser, Page } from "@playwright/test";
import { readFileSync } from "node:fs";
import { extname, join } from "node:path";
import { DatabaseSync } from "node:sqlite";

const KINDS: Record<string, string> = { ".js": "text/javascript", ".wasm": "application/wasm" };
/** What each device may have different: its own name and what it keeps of what it wrote. */
const OWN = ["changes", "device", "reached", "sqlite_sequence"];

/** In base 64: a list of numbers takes many times longer to reach the browser. */
type Bytes = { base64: string };

/** What all of them can see. Nothing in it is ever changed, as in a folder of Drive. */
export class Folder {
  changes: { device: string; bytes: Bytes }[] = [];
  copies: { size: number; bytes: Bytes }[] = [];
}

/** A browser of its own, that only knows of the others by the folder. */
export class Device {
  /** Every change of the folder that it has already seen. */
  private seen = 0;
  private sent = 0;
  private readonly page: Page;
  readonly name: string;
  private readonly folder: Folder;
  now = 0;

  private constructor(page: Page, name: string, folder: Folder) {
    this.page = page;
    this.name = name;
    this.folder = folder;
  }

  static async start(browser: Browser, name: string, folder: Folder, now: number) {
    const page = await (await browser.newContext()).newPage();
    await page.route("**/devices/**", (r) => {
      const file = new URL(r.request().url()).pathname.split("/").pop()!;
      if (!file) return r.fulfill({ contentType: "text/html", body: "<!doctype html><title>Device</title>" });
      const from = file === "worker.js" ? import.meta.dirname : join(import.meta.dirname, "../../../wasm");
      return r.fulfill({ contentType: KINDS[extname(file)]!, body: readFileSync(join(from, file)) });
    });
    await page.goto("/devices/");
    await page.evaluate(() => {
      const worker = new Worker("/devices/worker.js", { type: "module" });
      const waiting = new Map<number, [(v: unknown) => void, (e: Error) => void]>();
      worker.onmessage = ({ data: [id, value, error] }) => {
        const [done, failed] = waiting.get(id)!;
        if (error) failed(new Error(error));
        else done(value);
      };
      let n = 0;
      Object.assign(globalThis, { call: (...a: unknown[]) => new Promise((done, failed) => {
        waiting.set(++n, [done, failed]);
        worker.postMessage([n, ...a]);
      }) });
    });
    const device = new Device(page, name, folder);
    device.now = now;
    await device.call("open");
    await device.call("follow", name);
    return device;
  }

  private call<T = unknown>(job: string, ...args: unknown[]): Promise<T> {
    return this.page.evaluate(
      async ({ now, job, args }) => {
        type Based = { fromBase64: (t: string) => Uint8Array };
        const inside = (v: unknown): unknown => {
          if (Array.isArray(v)) return v.map(inside);
          return v && typeof v === "object" && "base64" in v ? (Uint8Array as unknown as Based).fromBase64(String(v.base64)) : v;
        };
        const outside = (v: unknown): unknown => {
          if (v instanceof Uint8Array) return { base64: (v as unknown as { toBase64: () => string }).toBase64() };
          return Array.isArray(v) ? v.map(outside) : v;
        };
        const call = (globalThis as unknown as { call: (...a: unknown[]) => Promise<unknown> }).call;
        return outside(await call(now, job, ...args.map(inside)));
      },
      { now: this.now, job, args },
    ) as Promise<T>;
  }

  async ask(method: string, path: string, body?: object) {
    const a = await this.call<{ status: number; body: string }>("ask", method, path, body && JSON.stringify(body));
    return { ok: a.status < 400, body: JSON.parse(a.body || "null") as unknown };
  }

  async read<T>(path: string) {
    const a = await this.ask("GET", path);
    if (!a.ok) throw new Error(`${path}: ${JSON.stringify(a.body)}`);
    return a.body as T;
  }

  /** Records the automatic ones that arrived. */
  catchUp = () => this.call<number>("catchUp");

  async upload() {
    const wrote = await this.call<Bytes[]>("wrote", this.sent);
    this.sent += wrote.length;
    this.folder.changes.push(...wrote.map((bytes) => ({ device: this.name, bytes })));
  }

  /** Its copy has everything that it saw, and nothing that the folder lacks. */
  async uploadCopy() {
    const bytes = await this.call<Bytes>("copy");
    this.folder.copies.push({ size: this.seen, bytes });
  }

  /** How many could not be done. */
  async download() {
    const best = this.folder.copies.toSorted((a, b) => b.size - a.size)[0];
    this.seen = this.folder.changes.length;
    return this.call<number>("join", best?.bytes, this.folder.changes.map((c) => c.bytes));
  }

  /** Everything that it has, table by table and in the order in which it was written. */
  async dump() {
    const db = new DatabaseSync(":memory:");
    // The copy of a whole database is opened from memory.
    (db as unknown as { deserialize: (b: Uint8Array) => void }).deserialize(Buffer.from((await this.call<Bytes>("copy")).base64, "base64"));
    const names = db.prepare("SELECT name FROM sqlite_schema WHERE type = 'table' ORDER BY name").all().map((r) => String(r.name));
    const lines = names.filter((n) => !OWN.includes(n)).flatMap((n) => db.prepare(`SELECT * FROM "${n}"`).all().map((r) => `${n} ${JSON.stringify(r, (_, v) => (v instanceof Uint8Array ? Buffer.from(v).toString("base64") : v))}`));
    db.close();
    return lines;
  }

  close = () => this.page.context().close();
}
