/**
 * The companions of the Banker and the eggs, pixel by pixel. Original drawings, made for Keel. It leaves the same
 * pictures for the web and for the app: `pnpm companions`.
 */
import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { crc32, deflateSync } from "node:zlib";
import { COMPANIONS, FRAMES, HEIGHT, WIDTH, type CompanionId } from "../src/features/companion/model/companions.ts";
import { DARK, EGG, EGGS, EXTRAS, LOOKS, RIMS, SHOTS, type Cell, type Color, type Shot } from "./companion-art.ts";

class Canvas {
  readonly cells: (Color | undefined)[];
  readonly width: number;
  readonly height: number;
  constructor(width: number, height: number) {
    this.width = width;
    this.height = height;
    this.cells = Array.from<Color | undefined>({ length: width * height });
  }
  at(x: number, y: number) {
    return x < 0 || y < 0 || x >= this.width || y >= this.height ? undefined : this.cells[y * this.width + x];
  }
  put(x: number, y: number, color: Color) {
    if (x >= 0 && y >= 0 && x < this.width && y < this.height) this.cells[y * this.width + x] = color;
  }
  draw(other: Canvas, x: number, y: number) {
    other.cells.forEach((c, i) => c && this.put(x + (i % other.width), y + Math.floor(i / other.width), c));
  }
}
const AROUND = [[1, 0], [-1, 0], [0, 1], [0, -1]] as const;

/** How far each leg is from where it stands. */
const GAITS = {
  still: [[0, 0, 0, 0]],
  walk: [[-1, 1, 1, -1], [0, 0, 0, 0], [1, -1, -1, 1], [0, 0, 0, 0]],
  run: [[-2, 2, -2, 2], [1, -1, 1, -1]],
};

function pictureOf(id: CompanionId, { pose, step = 0, eye = "open", mouth = false }: Shot, rim: Color): Canvas {
  const look = LOOKS[id];
  const c = look.colors;
  const g = new Canvas(WIDTH, HEIGHT);
  /** Over what is already there, each part gets a darker edge. */
  function paste(cells: Cell[]) {
    const mine = new Set(cells.map(([x, y]) => `${x},${y}`));
    for (const [x, y] of cells) for (const [dx, dy] of AROUND) if (g.at(x + dx, y + dy) && !mine.has(`${x + dx},${y + dy}`)) g.put(x + dx, y + dy, c.d);
    for (const [x, y, color] of cells) g.put(x, y, color);
  }
  function box(x: number, y: number, w: number, h: number, color: (i: number, j: number) => Color, round = 1): Cell[] {
    const cells: Cell[] = [];
    for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) if (Math.min(i, w - 1 - i) + Math.min(j, h - 1 - j) >= round) cells.push([x + i, y + j, color(i, j)]);
    return cells;
  }
  const coat = (w: number, h: number) => (i: number, j: number) => {
    if (look.stripes && j < h - 2 && i % 4 === 1 && i < w - 2) return look.stripes;
    if (look.patches && ((i > 1 && i < 5 && j < 2) || (i > 7 && i < 10 && j > 1 && j < 4))) return look.patches;
    if (j >= h - 2 || (look.belly === "#ffffff" && i > w - 5 && j > 1)) return look.belly;
    return c.a;
  };
  function leg(x: number, y: number, h: number, behind = false) {
    const color = behind ? c.d : c.a;
    paste(box(x, y, 2, h, (_, j) => (look.paw !== c.a && j >= h - 2 ? look.paw : color), 0));
  }
  const tail = (points: [number, number][]) =>
    paste(points.flatMap(([x, y], k): Cell[] => { const color = k >= points.length - 2 ? look.tip : look.tail; return [[x, y, color], [x, y + 1, color]]; }));
  function wing(x: number, y: number, up: boolean) {
    const { wing: color } = look;
    if (!color) return;
    const rows = up ? ["w....", "ww...", "www..", "wwww.", ".wwww"] : ["wwww.", ".wwww", "..www"];
    paste(rows.flatMap((r, j) => [...r].flatMap((k, i): Cell[] => (k === "w" ? [[x + i, y + j - (up ? 2 : 0), color]] : []))));
  }
  function face(x: number, y: number) {
    paste(look.head.flatMap((r, j) => [...r].flatMap((k, i): Cell[] => (k === "." ? [] : [[x + i, y + j, c[k] ?? c.a]]))));
    const put = (i: number, j: number, color: Color) => g.put(x + i, y + j, color);
    [2, 8].forEach((i, k) => {
      if (eye === "shut" || eye === "happy") {
        put(i, 6, look.lids ?? DARK);
        put(i + 1, eye === "happy" ? 5 : 6, look.lids ?? DARK);
        return;
      }
      for (const [a, b] of [[0, 0], [1, 0], [0, 1], [1, 1]] as const) put(i + a, 5 + b, DARK);
      const iris = look.iris?.[k];
      if (iris) for (const a of [0, 1]) put(i + (eye === "up" ? a : 0), eye === "up" ? 6 : 5 + a, iris);
      put(i + 1, 5, "#ffffff");
      if (eye === "up" && !iris) put(i, 6, "#ffffff");
    });
    if (look.kind === "dragon") {
      put(4, 7, c.n);
      put(7, 7, c.n);
      if (!mouth) put(8, 9, "#ffffff");
    } else {
      put(5, 7, c.n);
      put(6, 7, c.n);
      if (look.kind === "dog") { put(5, 6, c.n); put(6, 6, c.n); }
      if (id === "calico") { put(4, 8, c.n); put(5, 8, c.n); put(6, 7, "#f0b4ac"); }
    }
    if (mouth) for (const i of [5, 6]) { put(i, 8, "#8d3037"); put(i, 9, "#ee7f86"); }
  }
  const wag = [0, -1, 0, 1][step % 4]!;
  const { belly } = look;
  function chest(i: number, j: number) {
    if (look.patches && i < 4 && j > 2 && j < 6) return look.patches;
    if (look.stripes && j % 3 === 1 && i < 4) return look.stripes;
    return i > 5 ? belly : c.a;
  }
  if (pose === "sit") {
    tail(wag > 0 ? [[8, 23], [7, 22], [6, 21], [5, 20]] : [[8, 23], [7, 23], [6, 22], [5, 22]]);
    wing(5, 13, step > 5);
    paste(box(9, 13, 11, 12, chest, 2));
    leg(14, 20, 5);
    leg(17, 20, 5);
    face(9, 4);
    if (look.collar) paste(box(12, 14, 7, 1, () => look.collar!, 0));
  } else if (pose === "lie") {
    tail([[5, 22], [4, 23], [3, 23], [2, 23]]);
    paste(box(4, 18 - step, 17, 7 + step, coat(17, 7 + step), 2));
    wing(8, 17, false);
    leg(19, 23, 2);
    leg(23, 23, 2);
    face(15, 14);
  } else if (pose === "held") {
    tail([[12, 18], [11 + wag, 19], [10 + wag, 20], [10 + wag, 21]]);
    paste(box(12, 10, 8, 11, (i) => (i > 1 && i < 6 ? belly : c.a), 1));
    leg(10 - step, 12, 4);
    leg(20 + step, 12, 4);
    leg(12 + step, 20, 4);
    leg(18 - step, 20, 4);
    wing(5, 12, step === 0);
    face(10, 1);
  } else {
    const low = pose === "squat" ? 3 : 0;
    const air = pose === "jump";
    const bob = pose === "walk" || pose === "run" ? step % 2 : 0;
    const gait = (air ? GAITS.run : GAITS[pose === "run" || pose === "walk" ? pose : "still"])[step]!;
    tail(low || air ? [[5, 12 + low], [4, 11 + low], [4, 10 + low], [3, 9 + low]] : [[5, 13], [4, 12], [3, 11 + wag], [2, 10 + wag]]);
    const legs = air ? 4 : 6;
    leg(8 + gait[1]!, 19, legs, true);
    leg(17 + gait[3]!, 19, legs, true);
    paste(box(5, 13 + low - bob, 16, 7, coat(16, 7), 2));
    leg(6 + gait[0]! + (low ? 1 : 0), 19 + low, legs - low);
    leg(15 + gait[2]!, 19, legs);
    wing(8, 12 - bob + low, air || (pose === "run" && step === 0));
    face(16, 5 - bob);
  }
  const all = new Canvas(WIDTH, HEIGHT);
  for (let y = 0; y < HEIGHT; y++) for (let x = 0; x < WIDTH; x++) {
    const color = g.at(x, y) ?? (AROUND.some(([dx, dy]) => g.at(x + dx, y + dy)) ? rim : undefined);
    if (color) all.put(x, y, color);
  }
  return all;
}

function sheet(rim: Color): Canvas {
  const all = new Canvas(WIDTH * FRAMES.length, HEIGHT * (COMPANIONS.length + 1));
  COMPANIONS.forEach(({ id }, row) => FRAMES.forEach((f, column) => all.draw(pictureOf(id, SHOTS[f], rim), column * WIDTH, row * HEIGHT)));
  // In the middle of its frame, on its floor.
  EXTRAS.forEach(({ rows, colors }, column) => {
    const [left, top] = [column * WIDTH + Math.floor((WIDTH - rows[0]!.length) / 2), COMPANIONS.length * HEIGHT + HEIGHT - rows.length];
    rows.forEach((r, j) => [...r].forEach((k, i) => k !== "." && all.put(left + i, top + j, colors[k]!)));
  });
  return all;
}

function eggs(): Canvas {
  const width = EGG[0]!.length;
  const all = new Canvas(width * EGGS.length, EGG.length);
  EGGS.forEach((painted, n) => {
    const colors: Record<string, Color> = { o: RIMS.light, 1: painted[0]!, 2: painted[1]!, 3: painted[2]!, 4: "#ffffff" };
    EGG.forEach((r, j) => [...r].forEach((k, i) => k !== "." && all.put(n * width + i, j, colors[k]!)));
  });
  return all;
}

/** With as few colors as these have, a palette takes a quarter of what all the colors would. */
function png({ width, height, cells }: Canvas): Buffer {
  const colors = [...new Set(cells.filter((c) => c !== undefined))];
  const chunk = (type: string, data: Buffer) => {
    const body = Buffer.concat([Buffer.from(type, "ascii"), data]);
    const [size, sum] = [Buffer.alloc(4), Buffer.alloc(4)];
    size.writeUInt32BE(data.length);
    sum.writeUInt32BE(crc32(body));
    return Buffer.concat([size, body, sum]);
  };
  const head = Buffer.alloc(13);
  head.writeUInt32BE(width, 0);
  head.writeUInt32BE(height, 4);
  head.set([8, 3, 0, 0, 0], 8);
  const raw = Buffer.alloc((width + 1) * height);
  cells.forEach((c, i) => c && (raw[Math.floor(i / width) * (width + 1) + 1 + (i % width)] = colors.indexOf(c) + 1));
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", head),
    chunk("PLTE", Buffer.from(["#000000", ...colors].flatMap((c) => [1, 3, 5].map((i) => parseInt(c.slice(i, i + 2), 16))))),
    chunk("tRNS", Buffer.from([0])),
    chunk("IDAT", deflateSync(raw, { level: 9 })),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

const web = join(import.meta.dirname, "../src/features/companion/assets");
const app = join(import.meta.dirname, "../../android/app/src/main/res/drawable-nodpi");
const pictures = { companions_light: png(sheet(RIMS.light)), companions_dark: png(sheet(RIMS.dark)), eggs: png(eggs()) };
for (const folder of [web, app]) {
  mkdirSync(folder, { recursive: true });
  for (const [name, picture] of Object.entries(pictures)) writeFileSync(join(folder, `${name}.png`), picture);
}
console.log(Object.entries(pictures).map(([name, p]) => `${name} ${(p.length / 1000).toFixed(1)} kB`).join(", "));
