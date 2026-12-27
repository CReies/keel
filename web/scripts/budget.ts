/** Fails when what is downloaded to open Keel outgrows its budget. Run after `pnpm build`. */
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { gzipSync } from "node:zlib";

/** In kB: what there is today and a little room. Raising it is a decision, not a side effect. */
const BUDGET = { js: { raw: 880, gzip: 272 }, css: { raw: 90, gzip: 18 } };

const assets = join(import.meta.dirname, "../dist/assets");
const files = readdirSync(assets);
let over = false;
for (const [kind, limit] of Object.entries(BUDGET)) {
  const initial = files.filter((f) => f.startsWith("index-") && f.endsWith(`.${kind}`));
  if (!initial.length) throw new Error(`There is no initial ${kind} file in ${assets}`);
  const contents = initial.map((f) => readFileSync(join(assets, f)));
  const raw = contents.reduce((total, c) => total + c.length, 0) / 1000;
  const gzip = contents.reduce((total, c) => total + gzipSync(c).length, 0) / 1000;
  console.log(`${kind}: ${raw.toFixed(1)} of ${limit.raw} kB, ${gzip.toFixed(1)} of ${limit.gzip} kB with gzip`);
  over ||= raw > limit.raw || gzip > limit.gzip;
}
if (over) throw new Error("The initial files are over budget");
