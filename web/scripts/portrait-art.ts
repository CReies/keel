/** The faces of the companions, on 120 by 120. Original drawings, made for Keel. `portraits.ts` paints them. */
import type { CompanionId } from "../src/features/companion/model/companions.ts";

export type Mood = "awake" | "asleep";
type Eyes = { y?: number; x?: number; dark?: string; iris?: readonly [string, string]; slit?: boolean; pupil?: number; rx?: number; ry?: number };

const both = (d: string, extra: string) => `<path d="${d}" ${extra}/><path d="${d}" ${extra} transform="translate(120 0) scale(-1 1)"/>`;
const line = (d: string, color: string, w = 2.6) => `<path d="${d}" fill="none" stroke="${color}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"/>`;
const pair = (d: string, color: string, w: number) => line(d, color, w) + `<g transform="translate(120 0) scale(-1 1)">${line(d, color, w)}</g>`;

function eyes(mood: Mood, { y = 56, x = 16, dark = "#211a17", iris, slit = false, pupil = 1, rx = 5.2, ry = 6.4 }: Eyes): string {
  const at = [60 - x, 60 + x];
  if (mood === "asleep") return at.map((cx) => line(`M${cx - 7.5} ${y}q7.5 7 15 0`, dark, 4.2)).join("");
  return at
    .map((cx, i) =>
      iris
        ? `<ellipse cx="${cx}" cy="${y}" rx="8" ry="8" fill="${iris[i]}"/><ellipse cx="${cx}" cy="${y}" rx="${slit ? 3 : 4.6 * pupil}" ry="${slit ? 6 : 4.8 * pupil}" fill="${dark}"/><circle cx="${cx + 2}" cy="${y - 2.6}" r="1.9" fill="#fff"/>`
        : `<ellipse cx="${cx}" cy="${y}" rx="${rx}" ry="${ry}" fill="${dark}"/><circle cx="${cx + 1.7}" cy="${y - 2.4}" r="1.9" fill="#fff"/>`,
    )
    .join("");
}
const chest = (color: string, collar?: string) => `<path d="M26 122C26 98 42 86 60 86s34 12 34 36z" fill="${color}"/>${collar ? `<path d="M36 95q24 15 48 0" fill="none" stroke="${collar}" stroke-width="6.5"/><circle cx="60" cy="105" r="5" fill="#f2c14e"/>` : ""}`;
const muzzle = (y: number, dark: string) => line(`M60 ${y}v4q-5 6-11 2M60 ${y + 4}q5 6 11 2`, dark);
const DOG_NOSE = `<path d="M51.5 66.500q8.500-6 17 0q-.5 8.500-8.500 9.500q-8-1-8.500-9.500z" fill="#2a201c"/><ellipse cx="57.500" cy="67.500" rx="2.600" ry="1.300" fill="#fff" opacity=".45"/>`;

export const PORTRAITS: readonly { id: CompanionId; disc: readonly [light: string, dark: string]; draw: (m: Mood) => string }[] = [
  { id: "mutt", disc: ["#dfe7c9", "#46573a"], draw: (m) =>
      chest("#d68f48", "#3a3ca6") +
      `<path d="M60 20c23 0 33 16 33 37 0 23-15 38-33 38S27 80 27 57c0-21 10-37 33-37z" fill="#dd984f"/>` +
      `<path d="M60 23c5 12 6 25 10 38H50c4-13 5-26 10-38z" fill="#fbeed8"/><ellipse cx="60" cy="76" rx="20" ry="16.500" fill="#fbeed8"/>` +
      both("M41 25C22 20 10 36 13 58c1 13 9 20 15 14 7-7 5-29 15-40z", 'fill="#a9632c"') +
      eyes(m, {}) + muzzle(75, "#2a201c") + DOG_NOSE },
  { id: "collie", disc: ["#d5e3f3", "#36506b"], draw: (m) =>
      chest("#2c2f37") + `<path d="M36 122c2-20 10-32 24-32s22 12 24 32z" fill="#fff"/>` +
      both("M33 40C25 26 23 14 29 9c12 1 22 8 27 18z", 'fill="#2c2f37"') + both("M29 9c-9 3-15 14-13 25 9-1 18-7 21-15z", 'fill="#555a66"') +
      `<path d="M60 20c23 0 33 16 33 37 0 23-15 38-33 38S27 80 27 57c0-21 10-37 33-37z" fill="#2c2f37"/>` +
      `<path d="M60 20c6 0 8 1 8 1-1 14 0 28 6 38l-14 6-14-6c6-10 7-24 6-38 0 0 2-1 8-1z" fill="#fff"/><path d="M60 57c14 0 23 8 23 18S72 95 60 95s-23-10-23-20 9-18 23-18z" fill="#fff"/>` +
      eyes(m, m === "asleep" ? { dark: "#e8bd80", x: 18 } : { iris: ["#c98a3b", "#79b8ea"], x: 18 }) + muzzle(75, "#2a201c") + DOG_NOSE },
  { id: "tabby", disc: ["#f8e2c8", "#6a4a2c"], draw: (m) =>
      chest("#ea8f3f", "#1c7a52") +
      both("M25 56 23 17q0-6 5-3l28 19z", 'fill="#ea8f3f"') + both("M31 42 30 25l14 10z", 'fill="#f7b9a4"') +
      `<path d="M60 27c26 0 37 16 37 35 0 21-17 33-37 33S23 83 23 62c0-19 11-35 37-35z" fill="#f09c4b"/>` +
      line("M60 29v14M49 31l2 10M71 31l-2 10", "#c3601d", 5) + pair("M25 60l9 2M27 71l8-1", "#c3601d", 4.4) +
      `<ellipse cx="51.500" cy="78" rx="12" ry="9.500" fill="#fff3e2"/><ellipse cx="68.500" cy="78" rx="12" ry="9.500" fill="#fff3e2"/>` +
      eyes(m, m === "asleep" ? { x: 18, y: 57 } : { iris: ["#8fbf4d", "#8fbf4d"], slit: true, x: 18, y: 57 }) +
      `<path d="M55 69.500h10q0 4-5 6.500q-5-2.500-5-6.500z" fill="#d9626a"/>` + muzzle(75, "#3a2417") + pair("M40 77l-19-3M40 81l-18 4", "#fff", 1.6) },
  { id: "calico", disc: ["#cfe3e6", "#33525c"], draw: (m) =>
      chest("#2b2523") + `<path d="M35 122c0-20 8-34 25-34s25 14 25 34z" fill="#fff"/>` +
      both("M25 56 21 17q0-6 5-3l29 20z", 'fill="#2b2523"') + `<path d="M31 42 28 25l15 10z" fill="#8b6a68"/><path d="M89 42 92 25 77 35z" fill="#d79a72"/>` +
      `<path d="M60 27c26 0 37 16 37 35 0 21-17 33-37 33S23 83 23 62c0-19 11-35 37-35z" fill="#2b2523"/>` +
      `<path d="M52 28q9-2 19 0l-3 8-6-3-5 6z" fill="#cf7a35"/><path d="M66 43q10-5 21 1l-5 2q-8-2-15 1z" fill="#cf7a35"/><path d="M94 71q-3 11-14 17 8-9 9-17z" fill="#cf7a35"/>` +
      `<path d="M58 35c4 0 5 9 7 22 2 8 17 10 17 22 0 11-11 16-22 16s-22-5-22-16c0-12 13-14 15-22 2-13 2-22 5-22z" fill="#fff"/>` +
      eyes(m, m === "asleep" ? { x: 18, y: 57, dark: "#d9cf7a" } : { iris: ["#c9cf6a", "#c9cf6a"], pupil: 1.28, x: 18, y: 57 }) +
      `<path d="M53.500 67.500q6.500-3 13 0 .5 4-6.500 7.500-1 1-2.500 1.500-1 5.500-7.500 5.500-6.500-.5-5.500-5 1-3.500 6-3.500 3-.5 3-6z" fill="#211a17"/><path d="M61 66.600q4.500 0 5.500 1.200-.2 3-4 5.400z" fill="#f0b4ac"/>` +
      line("M60 77v3q4 6 11 2M60 80q-4 5-9 3", "#3a2a28") + pair("M39 78l-19-3M39 82l-18 4", "#fff", 1.6) },
  { id: "siamese", disc: ["#e4dcf5", "#50476b"], draw: (m) =>
      chest("#efe0c6", "#a13468") +
      both("M27 54 23 12q0-6 5-3l27 25z", 'fill="#573d34"') + both("M32 39 30 22l13 13z", 'fill="#a9796c"') +
      `<path d="M60 28c25 0 35 16 35 34 0 21-16 33-35 33S25 83 25 62c0-18 10-34 35-34z" fill="#f6ead5"/>` +
      `<path d="M60 42c9 0 26 6 26 26 0 17-13 25-26 25S34 85 34 68c0-20 17-26 26-26z" fill="#8a6759"/><path d="M60 52c7 0 18 7 18 20 0 13-9 19-18 19s-18-6-18-19c0-13 11-20 18-20z" fill="#573d34"/>` +
      eyes(m, m === "asleep" ? { x: 18, y: 57, dark: "#241814" } : { iris: ["#6fc0f2", "#6fc0f2"], slit: true, x: 18, y: 57 }) +
      `<path d="M55 69.500h10q0 4-5 6.500q-5-2.500-5-6.500z" fill="#241814"/>` + muzzle(75, "#1d120f") + pair("M40 77l-19-3M40 81l-18 4", "#c9b59b", 1.6) },
  { id: "dragon", disc: ["#f9dcd6", "#6b3f42"], draw: (m) =>
      both("M36 106C20 104 6 92 3 68c8 1 12 5 14 9 4-3 9-2 12 2 5 0 9 4 11 10z", 'fill="#ef7a5c"') +
      chest("#35a593") + `<path d="M43 122c0-18 7-28 17-28s17 10 17 28z" fill="#f7e2a0"/>` + line("M48 108h24M46 116h28", "#e0c06f", 2.4) +
      both("M37 33C26 27 22 16 26 6c9 3 19 11 23 22z", 'fill="#f7e2a0"') +
      both("M29 58C17 58 9 52 6 42c10-3 20 0 26 6z", 'fill="#ef7a5c"') +
      `<path d="M50 26q2-14 10-20q8 6 10 20z" fill="#ef7a5c"/>` +
      `<path d="M60 21c23 0 33 15 33 35 0 24-15 39-33 39S27 80 27 56c0-20 10-35 33-35z" fill="#3fb5a2"/>` +
      `<path d="M60 63c18 0 28 7 28 16 0 11-13 17-28 17s-28-6-28-17c0-9 10-16 28-16z" fill="#7fd6c4"/>` +
      `<g fill="#1f7567"><ellipse cx="50.500" cy="72" rx="2.600" ry="2"/><ellipse cx="69.500" cy="72" rx="2.600" ry="2"/></g><g fill="#ef7a5c" opacity=".55"><circle cx="35" cy="67" r="4.500"/><circle cx="85" cy="67" r="4.500"/></g>` +
      eyes(m, { y: 50, x: 16, rx: 6, ry: 7.4, dark: "#14312c" }) +
      line("M47 82q13 8 26 0", "#1f7567", 2.8) + `<path d="M50.500 83l3 6 3.500-4.500z" fill="#fff"/>` },
];
