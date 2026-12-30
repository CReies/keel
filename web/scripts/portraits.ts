/**
 * The faces of the companions of the Banker, for its icon: a column for each one, awake and asleep. It leaves the same
 * pictures for the web and for the app: `pnpm portraits`. It paints them with the browser of the tests.
 */
import { writeFileSync } from "node:fs";
import { join } from "node:path";
import { chromium } from "@playwright/test";
import { COMPANIONS } from "../src/features/companion/model/companions.ts";
import { FACE } from "../src/features/companion/model/portraits.ts";
import { PORTRAITS, type Mood } from "./portrait-art.ts";

const MOODS: Mood[] = ["awake", "asleep"];
const FOLDERS = ["../src/features/companion/assets", "../../android/app/src/main/res/drawable-nodpi"];

function face(id: string, mood: Mood, dark: boolean): string {
  const p = PORTRAITS.find((x) => x.id === id)!;
  const clip = `${id}-${mood}`;
  return `<svg viewBox="0 0 120 120" width="${FACE}" height="${FACE}"><clipPath id="${clip}"><circle cx="60" cy="60" r="60"/></clipPath><circle cx="60" cy="60" r="60" fill="${p.disc[dark ? 1 : 0]}"/><g clip-path="url(#${clip})"><g transform="translate(6 10) scale(.9)">${p.draw(mood)}</g></g></svg>`;
}

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: COMPANIONS.length * FACE, height: MOODS.length * FACE } });
for (const dark of [false, true]) {
  const faces = MOODS.flatMap((mood) => COMPANIONS.map((c) => face(c.id, mood, dark))).join("");
  await page.setContent(`<style>body{margin:0;display:grid;grid-template-columns:repeat(${COMPANIONS.length},${FACE}px);background:none}svg{display:block}</style>${faces}`);
  const picture = await page.screenshot({ omitBackground: true });
  for (const folder of FOLDERS) writeFileSync(join(import.meta.dirname, folder, `portraits_${dark ? "dark" : "light"}.png`), picture);
  console.log(`portraits_${dark ? "dark" : "light"} ${(picture.length / 1000).toFixed(1)} kB`);
}
await browser.close();
