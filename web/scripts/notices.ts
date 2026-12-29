import { execFileSync } from "node:child_process";
import { existsSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

/**
 * Writes `public/licencias.txt`: what Keel is made of and the notices each part asks to keep.
 * With `--check` it only says whether it is up to date. Without versions, an update rarely changes it.
 */
type Part = { name: string; license: string; dir?: string | undefined; authors?: string[] };
type Crate = { id: string; name: string; license: string | null; manifest_path: string; authors: string[]; source: string | null };
type Node = { id: string; deps: { pkg: string; dep_kinds: { kind: string | null }[] }[] };

const root = join(import.meta.dirname, "../..");
const out = join(root, "web/public/licencias.txt");
const run = (cmd: string, args: string[], cwd: string) => execFileSync(cmd, args, { cwd, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });

/** What ends up in the server, for the two processors it is published for. */
function crates(): Part[] {
  const found = new Map<string, Part>();
  for (const target of ["x86_64-unknown-linux-musl", "aarch64-unknown-linux-musl"]) {
    const m = JSON.parse(run("cargo", ["metadata", "--locked", "--format-version", "1", "--filter-platform", target], root)) as { packages: Crate[]; resolve: { nodes: Node[] } };
    const byId = new Map(m.packages.map((p) => [p.id, p]));
    const nodes = new Map(m.resolve.nodes.map((n) => [n.id, n]));
    const pending = m.packages.filter((p) => p.name === "keel-infrastructure").map((p) => p.id);
    const seen = new Set(pending);
    for (let id = pending.pop(); id; id = pending.pop()) {
      const p = byId.get(id)!;
      if (p.source) found.set(p.name, { name: p.name, license: p.license ?? "", dir: join(p.manifest_path, ".."), authors: p.authors });
      const next = nodes.get(id)!.deps.filter((d) => !seen.has(d.pkg) && d.dep_kinds.some((k) => k.kind === null)).map((d) => d.pkg);
      next.forEach((d) => seen.add(d));
      pending.push(...next);
    }
  }
  return [...found.values()];
}

/** What ends up in the page. The canvas of Node is only for its tests. */
function packages(): Part[] {
  const list = JSON.parse(run("pnpm", ["licenses", "list", "--prod", "--json"], join(root, "web"))) as Record<string, { name: string; license: string; paths: string[]; author?: string }[]>;
  return Object.values(list).flat().filter((p) => !p.name.startsWith("@napi-rs/"))
    .map((p) => ({ name: p.name, license: p.license, dir: p.paths[0], authors: p.author ? [p.author] : [] }));
}

/** Where there is a choice, the text of MIT is the short one. */
function texts({ dir, license }: Part): string[] {
  if (!dir || !existsSync(dir)) return [];
  const files = readdirSync(dir).filter((f) => /^(licen[cs]e|copying|notice|unlicense)/i.test(f) && !/\.(json|toml|rs|js)$/i.test(f)).toSorted();
  const isChoice = / OR |\//.test(license) && !license.includes(" AND ");
  const mit = files.filter((f) => /mit/i.test(f));
  return (isChoice && mit.length ? mit : files).map((f) => readFileSync(join(dir, f), "utf8"));
}

const tidy = (t: string) => t.replaceAll("\r", "").replaceAll("\t", "  ").replaceAll(/[ ]+$/gm, "").replaceAll(/\n{3,}/g, "\n\n").trim();
const isCopyright = (line: string) => /^\s*(copyright\b|\(c\)|©)/i.test(line) && !/^\s*copyright (notice|license|owner|holder|and )/i.test(line);

/** The same text is written once, with who asks for it. */
function written(parts: Part[]): string {
  const groups = new Map<string, { body: string; who: string[] }>();
  for (const p of parts.toSorted((a, b) => (a.name < b.name ? -1 : 1))) {
    const own = texts(p).map(tidy);
    if (!own.length) own.push(`Licencia: ${p.license}. El paquete no trae su texto; el de esa licencia está en otra parte de este archivo.`);
    for (const text of own) {
      const lines = text.split("\n");
      // Those inside the text of the Apache license are an example.
      const isApache = text.includes("Apache License");
      const rights = isApache ? [] : lines.filter(isCopyright).map((l) => l.trim());
      const body = tidy(lines.filter((l) => isApache || !isCopyright(l)).join("\n"));
      const key = body.replaceAll(/\s+/g, " ").toLowerCase();
      const g = groups.get(key) ?? { body, who: [] };
      const by = rights.length ? rights : (p.authors ?? []).map((x) => x.replace(/ <[^>]*>/, ""));
      g.who.push(`${p.name} (${p.license})${by.length ? `\n    ${[...new Set(by)].join("\n    ")}` : ""}`);
      groups.set(key, g);
    }
  }
  return [...groups.values()].map((g) => `${"-".repeat(72)}\n${[...new Set(g.who)].join("\n")}\n\n${g.body}\n`).join("\n");
}

const kept = (name: string) => tidy(readFileSync(join(import.meta.dirname, "notices", `${name}.txt`), "utf8"));
const font = (name: string) => tidy(readFileSync(join(root, "web/src/font", name), "utf8"));
const title = (t: string) => `\n${"=".repeat(72)}\n${t}\n${"=".repeat(72)}\n`;

const text = `Keel es software libre bajo la GNU Affero General Public License 3.0 o posterior.
Su código está en https://github.com/CReies/keel

Aquí está lo que usa de otras personas, con los avisos que piden conservar.
Lo escribe \`pnpm notices\`; no se edita a mano.
${title("Tipografías")}
Keel Sans es una copia modificada de Ancízar Sans.

${font("OFL.txt")}

${"-".repeat(72)}
Keel Dots es una copia modificada de Doto.

${font("OFL-doto.txt")}
${title("Iconos de la app")}
Vienen de Lucide.

${tidy(readFileSync(join(root, "android/app/LICENSE-lucide.txt"), "utf8"))}
${title("Datos")}
La TRM y los valores de los fondos son de la Superintendencia Financiera de Colombia, publicados
en https://www.datos.gov.co con licencia CC BY-SA 4.0:
https://creativecommons.org/licenses/by-sa/4.0/deed.es

Las tasas entre otras monedas son de los bancos centrales, a través de https://frankfurter.dev
${title("Servidor")}
SQLite, de dominio público: https://sqlite.org/copyright.html

${written(crates())}${title("Web, y lector de PDF de la app")}
${written(packages())}${title("App de Android")}
AndroidX y Jetpack Compose (The Android Open Source Project), Kotlin, kotlinx.coroutines y
kotlinx.serialization (JetBrains s.r.o. y colaboradores), OkHttp y Okio (Square, Inc.) y
JSpecify (The JSpecify Authors), bajo la Apache License 2.0.

OkHttp incluye la Public Suffix List, de Mozilla y colaboradores, bajo la Mozilla Public
License 2.0. Su código está en https://publicsuffix.org/list/

${kept("apache")}
`;

// With its mark, a browser reads it as what it is.
const whole = `\uFEFF${text}`;
if (process.argv.includes("--check")) {
  if (!existsSync(out) || readFileSync(out, "utf8") !== whole) {
    console.error("The notices of others are not up to date: run `pnpm notices`.");
    process.exit(1);
  }
  console.log("The notices of others are up to date.");
} else {
  writeFileSync(out, whole);
  console.log(`${Math.round(Buffer.byteLength(whole) / 1024)} kB in ${out}`);
}
