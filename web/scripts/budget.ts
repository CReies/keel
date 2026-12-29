/** Fails when what is downloaded to open Keel outgrows its budget. Run after `pnpm build`. */
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { gzipSync } from "node:zlib";

/** In kB: what there is today and a little room. Raising it is a decision, not a side effect. */
const BUDGET = { js: { raw: 880, gzip: 272 }, css: { raw: 90, gzip: 18 } };

const dist = join(import.meta.dirname, "../dist");
/** All that the page asks for by itself, whatever it is called. */
const files = [...readFileSync(join(dist, "index.html"), "utf8").matchAll(/(?:src|href)="\/(assets\/[^"]+)"/g)].map((m) => m[1]!);
let over = false;
for (const [kind, limit] of Object.entries(BUDGET)) {
  const initial = files.filter((f) => f.endsWith(`.${kind}`));
  if (!initial.length) throw new Error(`There is no initial ${kind} file in ${dist}`);
  const contents = initial.map((f) => readFileSync(join(dist, f)));
  const raw = contents.reduce((total, c) => total + c.length, 0) / 1000;
  const gzip = contents.reduce((total, c) => total + gzipSync(c).length, 0) / 1000;
  console.log(`${kind}: ${raw.toFixed(1)} of ${limit.raw} kB, ${gzip.toFixed(1)} of ${limit.gzip} kB with gzip`);
  over ||= raw > limit.raw || gzip > limit.gzip;
}
if (over) throw new Error("The initial files are over budget");
