/**
 * Runs the linter. What was already there when a rule arrived is in `lint-pending.json`, file by file: nothing can be
 * added to it by accident, and what gets fixed has to leave it. `pnpm lint --write` writes it again.
 */
import { spawnSync } from "node:child_process";
import { readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

type Finding = { message: string; code: string; filename: string; labels: { span: { line: number } }[] };
/** How many times each file breaks each rule. */
type Pending = Record<string, Record<string, number>>;

const WEB = join(import.meta.dirname, "..");
const LIST = join(WEB, "lint-pending.json");

// With Node and not through `.bin`, which on Windows is not a program.
const run = spawnSync(process.execPath, [join(WEB, "node_modules/oxlint/bin/oxlint"), "--format=json", "."], { cwd: WEB, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
if (run.error || !run.stdout.startsWith("{")) throw new Error(`The linter did not run: ${run.error?.message ?? run.stdout + run.stderr}`);
const findings = (JSON.parse(run.stdout) as { diagnostics: Finding[] }).diagnostics;

const found: Pending = {};
for (const { code, filename } of findings) {
  const files = (found[code] ??= {});
  files[filename] = (files[filename] ?? 0) + 1;
}

if (process.argv.includes("--write")) {
  const sorted = <T>(o: Record<string, T>) => Object.fromEntries(Object.entries(o).sort(([a], [b]) => (a < b ? -1 : 1)));
  const all = Object.entries(found).map(([rule, files]) => [rule, sorted(files)]);
  writeFileSync(LIST, `${JSON.stringify(sorted(Object.fromEntries(all)), null, 2)}\n`);
}

const pending = JSON.parse(readFileSync(LIST, "utf8")) as Pending;
const wrong: string[] = [];
for (const [rule, files] of Object.entries(found)) {
  for (const [file, count] of Object.entries(files)) {
    if (count <= (pending[rule]?.[file] ?? 0)) continue;
    const lines = findings.filter((f) => f.code === rule && f.filename === file);
    wrong.push(...lines.map((f) => `${file}:${f.labels[0]?.span.line ?? 1} ${rule} ${f.message}`));
  }
}
for (const [rule, files] of Object.entries(pending)) {
  for (const [file, count] of Object.entries(files)) {
    const now = found[rule]?.[file] ?? 0;
    if (now < count) wrong.push(`${file} ${rule} is down to ${now} from ${count}: run \`pnpm lint --write\``);
  }
}

if (wrong.length) {
  console.error(wrong.join("\n"));
  process.exitCode = 1;
}
const left = Object.values(pending).flatMap((files) => Object.values(files)).reduce((a, b) => a + b, 0);
console.log(`${wrong.length} to fix now, ${left} pending in lint-pending.json`);
