/**
 * Compares two versions of the web pixel by pixel, with the same data and at the same time.
 * `pnpm compare FOLDER` takes the version before from a folder with its `keel` and its `dist`, and compares it with the
 * compiled server and `dist` of here. Also says where the HTML changed, which may be on purpose.
 *   --screens=categories,…  only those whose name starts like that
 *   --looks=keel,neon       all of them unless told otherwise
 *   --after=FOLDER          another `dist` instead of the one of here
 *   --out=FOLDER            where the pictures of what changed are left
 */
import { chromium, devices, request, type Browser, type BrowserContextOptions, type Page } from "@playwright/test";
import { spawn, type ChildProcess } from "node:child_process";
import { cpSync, existsSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join, resolve } from "node:path";
import { parseArgs } from "node:util";
import { THEMES } from "../src/features/appearance/model/themes.ts";
import { put } from "./data.ts";
import { startModel } from "./model.ts";
import { startPrices } from "./prices.ts";
import { fill, screensOf, type Screen } from "./screens.ts";

const { values: options, positionals } = parseArgs({
  allowPositionals: true,
  options: { screens: { type: "string", default: "" }, looks: { type: "string", default: "" }, after: { type: "string", default: "dist" }, out: { type: "string", default: join(homedir(), ".cache/keel-shots") } },
});
if (!positionals[0]) throw new Error("Which folder has the version before?");
const BEFORE = resolve(positionals[0]);
const OUT = resolve(options.out);
const NOW = new Date();

/** Both versions are seen at the same address: the page writes it. */
const ADDRESS = "http://keel.localhost";

const SIZES: Record<string, BrowserContextOptions> = {
  mobile: devices["Pixel 7"]!,
  desktop: { ...devices["Desktop Chrome"], viewport: { width: 1360, height: 850 } },
};

/** The servers never go out to the internet. */
async function startServer(keel: string, web: string, data: string, port: number, outside: Record<string, string>) {
  const child = spawn(keel, { env: { ...process.env, ...outside, KEEL_DATA: data, KEEL_WEB: web, KEEL_PORT: String(port), NO_COLOR: "1" } });
  const code = await new Promise<string>((ready, fail) => {
    let output = "";
    const read = (t: Buffer) => {
      output += t.toString();
      if (output.includes("is ready")) ready(/password: ([0-9a-f]+)/.exec(output)?.[1] ?? "");
    };
    child.stdout.on("data", read);
    child.stderr.on("data", read);
    child.on("error", fail);
    child.on("exit", () => fail(new Error(`Keel did not start:\n${output}`)));
  });
  child.removeAllListeners("exit");
  return { child, url: `http://127.0.0.1:${port}`, code };
}

const stop = (child: ChildProcess) =>
  new Promise((done) => {
    child.once("exit", done);
    child.kill();
  });

/** What React and the components number by themselves depends on how many there are: only who points to whom matters. */
function htmlOf(raw: string) {
  const seen = new Map<string, string>();
  return raw.replace(/_r_[0-9a-z]+_|«r[0-9a-z]+»/g, (id) => seen.get(id) ?? (seen.set(id, `#${seen.size}`), `#${seen.size - 1}`));
}

async function show(page: Page, s: Screen, still: boolean) {
  if (s.name === "categories-loading") {
    // Stop the previous screen from filling the saved queries again as they are cleared.
    await page.route("**/compare-blank", (r) => r.fulfill({ contentType: "text/html", body: "<body></body>" }));
    await page.goto(ADDRESS + "/compare-blank");
  }
  await s.prepare?.(page);
  await page.goto(ADDRESS + s.path);
  await page.locator("main h1, main p").first().waitFor();
  if (s.name === "categories-loading") await page.getByText("Cargando…").waitFor();
  else await page.waitForLoadState("networkidle");
  if (s.name === "categories-failure") await page.getByRole("button", { name: "Reintentar" }).waitFor();
  await s.act?.(page);
  await page.evaluate(() => document.fonts.ready);
  // The adornments arrive once the browser has nothing else to do, and the sheets take a moment to open.
  await page.waitForTimeout(still ? 700 : 450);
  const picture = await page.screenshot({ fullPage: !s.act, animations: "disabled", caret: "hide" });
  const html = htmlOf(await page.evaluate(() => document.body.outerHTML));
  await page.unrouteAll({ behavior: "ignoreErrors" });
  return { picture, html };
}

/** How many pixels are not the same, with a picture of where. */
const difference = (page: Page, a: Buffer, b: Buffer) =>
  page.evaluate(
    async (both) => {
      const read = async (text: string) => {
        const image = await createImageBitmap(await (await fetch(`data:image/png;base64,${text}`)).blob());
        const canvas = new OffscreenCanvas(image.width, image.height);
        const context = canvas.getContext("2d")!;
        context.drawImage(image, 0, 0);
        return context.getImageData(0, 0, image.width, image.height);
      };
      const [x, y] = [await read(both[0]!), await read(both[1]!)];
      if (x.width !== y.width || x.height !== y.height) return { count: Math.abs(x.width * x.height - y.width * y.height) || 1, picture: "" };
      const canvas = document.createElement("canvas");
      [canvas.width, canvas.height] = [x.width, x.height];
      const out = new ImageData(x.width, x.height);
      let count = 0;
      for (let i = 0; i < x.data.length; i += 4) {
        const same = x.data[i] === y.data[i] && x.data[i + 1] === y.data[i + 1] && x.data[i + 2] === y.data[i + 2];
        if (!same) count++;
        out.data.set(same ? [255, 255, 255, 255] : [220, 0, 0, 255], i);
      }
      canvas.getContext("2d")!.putImageData(out, 0, 0);
      return { count, picture: canvas.toDataURL().split(",")[1]! };
    },
    [a.toString("base64"), b.toString("base64")],
  );

function firstChange(a: string, b: string) {
  let i = 0;
  while (a[i] === b[i]) i++;
  return `${a.slice(Math.max(0, i - 40), i + 60)}\n      → ${b.slice(Math.max(0, i - 40), i + 60)}`;
}

const outside = { prices: await startPrices(), model: await startModel() };
const env = { KEEL_PRICES: outside.prices.url, KEEL_RATES: "off", KEEL_PROVIDERS: outside.model.url, KEEL_DISCORD: outside.model.url, KEEL_TELEGRAM: outside.model.url };
const folders = { seed: join(OUT, "data-seed"), before: join(OUT, "data-before"), after: join(OUT, "data-after") };
rmSync(join(OUT, "changed"), { recursive: true, force: true });
for (const f of Object.values(folders)) rmSync(f, { recursive: true, force: true });
mkdirSync(join(OUT, "changed"), { recursive: true });
mkdirSync(folders.seed);
const here = { keel: resolve("../target/release/keel"), dist: resolve(options.after) };
for (const f of [join(BEFORE, "keel"), join(BEFORE, "dist"), here.keel, here.dist]) if (!existsSync(f)) throw new Error(`${f} is missing`);

const first = await startServer(join(BEFORE, "keel"), join(BEFORE, "dist"), folders.seed, 8190, env);
const { session, ids } = await fill(first.url, first.code);
await stop(first.child);
cpSync(folders.seed, folders.before, { recursive: true });
cpSync(folders.seed, folders.after, { recursive: true });
const before = await startServer(join(BEFORE, "keel"), join(BEFORE, "dist"), folders.before, 8191, env);
const after = await startServer(here.keel, here.dist, folders.after, 8192, env);

const only = options.screens.split(",").filter(Boolean);
const screens = screensOf(ids).filter((s) => !only.length || only.some((o) => s.name.startsWith(o)));
const looks = options.looks ? options.looks.split(",") : THEMES.map((t) => t.id);
const tally = { compared: 0, pixels: 0, html: 0, again: 0 };

type Run = { look: string; mode: string; size: string };

async function open(browser: Browser, { mode, size }: Run) {
  const context = await browser.newContext({ ...SIZES[size], storageState: known, locale: "es-CO", timezoneId: "America/Bogota", serviceWorkers: "block", reducedMotion: "reduce" });
  const page = await context.newPage();
  await page.clock.setFixedTime(NOW);
  await page.addInitScript((m) => localStorage.setItem("keel-theme", m), mode);
  // The look arrives from the server: from here on, it is already known when a page opens.
  await page.goto(ADDRESS);
  await page.waitForLoadState("networkidle");
  return page;
}

/** The browser does not always paint the edge of a curve the same way: only what is different every time counts. */
const TRIES = 3;

async function compare(name: string, pages: Page[], s: Screen, still: boolean) {
  tally.compared++;
  for (let tried = 1; ; tried++) {
    const [a, b] = await Promise.all(pages.map((page) => show(page, s, still)));
    const d = a!.picture.equals(b!.picture) ? { count: 0, picture: "" } : await difference(blank, a!.picture, b!.picture);
    if ((d.count || a!.html !== b!.html) && tried < TRIES) continue;
    if (tried > 1 && !d.count && a!.html === b!.html) tally.again++;
    report(name, a!, b!, d);
    return;
  }
}

type Shown = Awaited<ReturnType<typeof show>>;
function report(name: string, a: Shown, b: Shown, d: { count: number; picture: string }) {
  if (a.html !== b.html) {
    tally.html++;
    console.log(`  html ${name}: ${firstChange(a.html, b.html)}`);
  }
  if (!d.count) return;
  tally.pixels++;
  console.log(`DIFFERENT ${name}: ${d.count} pixels`);
  writeFileSync(join(OUT, "changed", `${name}-before.png`), a.picture);
  writeFileSync(join(OUT, "changed", `${name}-after.png`), b.picture);
  if (d.picture) writeFileSync(join(OUT, "changed", `${name}-where.png`), Buffer.from(d.picture, "base64"));
}

async function wear(look: string) {
  for (const { url } of [before, after]) {
    const api = await request.newContext({ baseURL: url, storageState: session });
    await put(api, "/look", { changes: [{ key: "active", value: { theme: look }, ago: 0 }] });
    await api.dispose();
  }
}

async function compareAll(run: Run) {
  await wear(run.look);
  const pages = await Promise.all(browsers.map((b) => open(b, run)));
  for (const s of screens) await compare(`${run.look}-${run.mode}-${run.size}-${s.name}`, pages, s, run.look === "seasons");
  for (const page of pages) await page.context().close();
  console.log(`${run.look}, ${run.mode}, ${run.size}: ${tally.compared} compared, ${tally.pixels} look different, ${tally.html} with other HTML, ${tally.again} were the same when seen again`);
}

const known = { ...session, cookies: session.cookies.map((c) => ({ ...c, domain: "keel.localhost" })) };
const browsers = await Promise.all([before, after].map(({ url }) => chromium.launch({ args: [`--host-resolver-rules=MAP keel.localhost ${new URL(url).host}`] })));
const blank = await browsers[0]!.newPage();
try {
  const runs = looks.flatMap((look) => ["light", "dark"].flatMap((mode) => Object.keys(SIZES).map((size) => ({ look, mode, size }))));
  for (const run of runs) await compareAll(run);
} finally {
  await Promise.all(browsers.map((b) => b.close()));
  await Promise.all([stop(before.child), stop(after.child)]);
  outside.prices.close();
  outside.model.close();
  for (const f of Object.values(folders)) rmSync(f, { recursive: true, force: true });
}
if (tally.pixels) process.exitCode = 1;
