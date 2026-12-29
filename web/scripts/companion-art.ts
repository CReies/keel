/** How each companion and each egg looks, letter by letter. `companions.ts` paints them. */
import type { Frame } from "../src/api/types/companion/Frame";
import type { CompanionId } from "../src/features/companion/model/companions.ts";

export type Color = string;
export type Cell = [x: number, y: number, color: Color];
type Pose = "stand" | "walk" | "run" | "jump" | "squat" | "sit" | "lie" | "held";
export type Shot = { pose: Pose; step?: number; eye?: "open" | "shut" | "happy" | "up"; mouth?: boolean };
type Look = {
  kind: "dog" | "cat" | "dragon";
  /** 12 by 10, that look to whoever looks at them. */
  head: string[];
  /** `a` is the coat, `d` the line between two parts and `n` the nose. The rest are of its head. */
  colors: Record<string, Color> & { a: Color; d: Color; n: Color };
  paw: Color; tail: Color; tip: Color; belly: Color;
  stripes?: Color; iris?: [Color, Color]; collar?: Color; wing?: Color;
  /** Spots on the coat, over its letters in `colors`. */
  mottle?: string[];
  /** For the closed eyes, over a dark coat. */
  lids?: Color;
};

export const LOOKS: Record<CompanionId, Look> = {
  mutt: {
    kind: "dog", paw: "#fbeed8", tail: "#dd984f", tip: "#fbeed8", belly: "#fbeed8", collar: "#3a3ca6",
    colors: { a: "#dd984f", b: "#a9632c", c: "#fbeed8", d: "#8a4f22", n: "#2a201c" },
    head: ["...aaccaa...", "..aaaccaaa..", ".baaaccaaab.", "bbaaaccaaabb", "bbaaaccaaabb", "bbaaaccaaabb", "bbaaccccaabb", "bbaccccccabb", ".b.cccccc.b.", "....cccc...."],
  },
  collie: {
    kind: "dog", paw: "#ffffff", tail: "#30333c", tip: "#ffffff", belly: "#ffffff", iris: ["#c98a3b", "#79b8ea"], lids: "#f4efe2",
    colors: { a: "#30333c", b: "#5a5f6c", c: "#ffffff", d: "#15171c", n: "#15171c" },
    head: [".bb......bb.", "bbaa.cc.aabb", "b.aaaccaaa.b", "..aaaccaaa..", ".aaaaccaaaa.", ".aaaaccaaaa.", ".aaaccccaaa.", ".aaccccccaa.", "..cccccccc..", "...cccccc..."],
  },
  tabby: {
    kind: "cat", paw: "#fff3e2", tail: "#f09c4b", tip: "#c3601d", belly: "#f09c4b", stripes: "#c3601d", iris: ["#5f8f22", "#5f8f22"], collar: "#1c7a52",
    colors: { a: "#f09c4b", c: "#fff3e2", q: "#f7b9a4", s: "#c3601d", d: "#a94f14", n: "#d9626a" },
    head: ["a..........a", "aa........aa", "aqa......aqa", "aaaasaasaaaa", "aaaasaasaaaa", "saaaaaaaaaas", "aaaaaaaaaaaa", "saaaccccaaas", ".aaaccccaaa.", "..aaccccaa.."],
  },
  calico: {
    kind: "cat", paw: "#ffffff", tail: "#1d1715", tip: "#1d1715", belly: "#ffffff", iris: ["#c9cf6a", "#c9cf6a"], lids: "#f4efe2",
    colors: { a: "#1d1715", c: "#ffffff", q: "#a57f7a", o: "#c06a2b", k: "#70401f", d: "#060404", n: "#f0a9a4" },
    head: ["a..........a", "aa........aa", "aqa......aka", "aaaaaaaakaaa", "akaaaaaoooaa", "aaaaaacaaaaa", "aaaaaccaaaaa", "akaacccccaaa", ".aaccccccaa.", "..cccccccc.."],
    // Flecks all over the back and the haunches, as a tortoiseshell has them.
    mottle: ["....k......o....", ".oo....k..ooo...", "..ok......ko....", "kk....oo........", ".o...ko....k....", "....k...........", "..oo............", ".ko.............", "....o...........", ".k.ok..........."],
  },
  siamese: {
    kind: "cat", paw: "#573d34", tail: "#573d34", tip: "#573d34", belly: "#f3e6cf", iris: ["#3f9fe0", "#3f9fe0"], collar: "#a13468",
    colors: { a: "#f3e6cf", m: "#573d34", q: "#a9796c", d: "#b89f80", n: "#1d120f" },
    head: ["m..........m", "mm........mm", "mqm......mqm", "aaaaaaaaaaaa", "aaaammmmaaaa", "aaammmmmmaaa", "aaammmmmmaaa", "aaammmmmmaaa", ".aammmmmmaa.", "..aammmmaa.."],
  },
  dragon: {
    kind: "dragon", paw: "#3fb5a2", tail: "#3fb5a2", tip: "#ef7a5c", belly: "#f7e2a0", wing: "#ef7a5c",
    colors: { a: "#3fb5a2", c: "#8bdccb", h: "#f3d98a", r: "#ef7a5c", d: "#1f7567", n: "#1f7567" },
    head: [".h...rr...h.", ".hh.rrrr.hh.", "..aaaaaaaa..", "r.aaaaaaaa.r", "rraaaaaaaarr", ".raaaaaaaar.", "..aaaaaaaa..", ".cccccccccc.", ".cccccccccc.", "..cccccccc.."],
  },
};

export const SHOTS: Record<Frame, Shot> = {
  walk0: { pose: "walk" }, walk1: { pose: "walk", step: 1 }, walk2: { pose: "walk", step: 2 }, walk3: { pose: "walk", step: 3 },
  run0: { pose: "run" }, run1: { pose: "run", step: 1 },
  sit0: { pose: "sit" }, sit1: { pose: "sit", step: 7 }, blink: { pose: "sit", eye: "shut" }, talk: { pose: "sit", mouth: true }, think: { pose: "sit", eye: "up" },
  sleep0: { pose: "lie", eye: "shut" }, sleep1: { pose: "lie", step: 1, eye: "shut" },
  held0: { pose: "held", mouth: true }, held1: { pose: "held", step: 1, mouth: true },
  fall: { pose: "jump" }, happy: { pose: "jump", eye: "happy", mouth: true }, squat: { pose: "squat", eye: "shut" }, roar: { pose: "stand", eye: "happy", mouth: true },
};

/** What they leave behind, each one in a frame of its own under theirs. */
export const EXTRAS: { rows: string[]; colors: Record<string, Color> }[] = [
  { colors: { o: "#4b2e1c", b: "#8a5a36" }, rows: [".....oo.....", "....obbo....", "....obbbo...", "..oobbbboo..", ".obbbbbbbbo.", ".oobbbbbboo.", "obbbbbbbbbbo", "obbbbbbbbbbo", ".oooooooooo."] },
  { colors: { r: "#e8542f", y: "#ffc94a" }, rows: ["........rrr.....", "....rrrrrrrrr...", "...rrryyyrrrrr..", "rrryyyyyyyyrrrr.", "rryyyyyyyyyyrrr.", "rrrryyyyyyrrrr..", "...rrrrryyrrr...", "......rrrrr....."] },
  { colors: { r: "#e8542f", y: "#ffc94a" }, rows: ["......rrrr......", "...rrrrrrrrrr...", "..rrrryyyyrrrrr.", "rrryyyyyyyyyrrrr", "rryyyyyyyyyyyrr.", "rrrryyyyyyyrrrr.", "....rrryyrrrr...", ".....rrrr......."] },
  { colors: { p: "#e2557f", w: "#ffd3e0" }, rows: [".pp...pp.", "pwpp.pppp", "pwppppppp", "ppppppppp", ".ppppppp.", "..ppppp..", "...ppp...", "....p...."] },
  { colors: { z: "#8aa0b4" }, rows: ["zzzzzz", "....zz", "...zz.", "..zz..", ".zz...", "zzzzzz"] },
  { colors: { y: "#ffc94a", w: "#fff3c4" }, rows: ["...y...", "...y...", "..ywy..", "yywwwyy", "..ywy..", "...y...", "...y..."] },
];

/** An egg and what is painted on it: `1` is the shell, `2` and `3` its bands, `4` the light. */
export const EGG = ["......oooo......", "....oo1111oo....", "...o11411111o...", "..o1141111111o..", "..o1411111111o..", ".o222222222222o.", ".o232232232232o.", "o22222222222222o", "o11111111111111o", "o13111311131113o", "o31313131313131o", "o13111311131113o", "o11111111111111o", ".o222222222222o.", ".o223223223223o.", "..o2222222222o..", "...oo111111oo...", ".....oooooo....."];
export const EGGS: Color[][] = [
  ["#f7c948", "#e2557f", "#fff3c4"],
  ["#8fd3c4", "#3a6fc4", "#ffffff"],
  ["#f6a5bd", "#8a4fbf", "#fff0f5"],
  ["#a9cbf5", "#e8743b", "#fff3e0"],
  ["#c5e08a", "#2f8a5f", "#ffffff"],
];

export const DARK = "#120e0c";
/** Around all of it, so that it is told apart over any color: one for the light themes, one for the dark ones. */
export const RIMS = { light: "#1a1512", dark: "#efe9da" };
