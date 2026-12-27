/**
 * The drawings of the adornments, from `themes/adornments.json`: each piece ends where it goes, with nothing left to
 * place, so that the web and the app only have to paint paths.
 */
type Matrix = readonly [a: number, b: number, c: number, d: number, e: number, f: number];
type Place = [x: number, y: number, scale?: number, turn?: number];
type Raw = {
  d?: string; of?: string; fill?: string; stroke?: string; width?: number; alpha?: number; fades?: boolean;
  /** The same thing around its center, this many times. */ turns?: number; over?: number;
  own?: string; other?: string; at?: Place; move?: string; from?: [number, number]; phase?: number;
};
export type Move = { kind: string; x: number; y: number; phase: number };
export type Piece = { d: string; paint: string; stroke?: number; alpha?: number; fades?: true; move?: Move };
export type Shapes = Record<string, Raw[]>;

const ONE: Matrix = [1, 0, 0, 1, 0, 0];
const then = (m: Matrix, n: Matrix): Matrix => [m[0] * n[0] + m[2] * n[1], m[1] * n[0] + m[3] * n[1], m[0] * n[2] + m[2] * n[3], m[1] * n[2] + m[3] * n[3], m[0] * n[4] + m[2] * n[5] + m[4], m[1] * n[4] + m[3] * n[5] + m[5]];
const turned = (degrees: number): Matrix => {
  const [c, s] = [Math.cos((degrees * Math.PI) / 180), Math.sin((degrees * Math.PI) / 180)];
  return [c, s, -s, c, 0, 0];
};
const placed = ([x, y, scale = 1, turn = 0]: Place): Matrix => then(then([1, 0, 0, 1, x, y], turned(turn)), [scale, 0, 0, scale, 0, 0]);
const sizeOf = (m: Matrix) => Math.hypot(m[0], m[1]);
const round = (n: number) => String(Math.round(n * 100) / 100 + 0);

const TAKES: Record<string, number> = { M: 2, L: 2, H: 1, V: 1, C: 6, S: 4, Q: 4, T: 2, A: 7, Z: 0 };

/** The same path, moved. Everything ends up absolute. */
export function moved(d: string, m: Matrix): string {
  let out = "";
  let [x, y, startX, startY] = [0, 0, 0, 0];
  const put = (px: number, py: number) => `${round(m[0] * px + m[2] * py + m[4])} ${round(m[1] * px + m[3] * py + m[5])}`;
  function segment(kind: string, n: number[], dx: number, dy: number) {
    if (kind === "H" || kind === "V") {
      [x, y] = kind === "H" ? [n[0]! + dx, y] : [x, n[0]! + dy];
      out += `L${put(x, y)}`;
    } else if (kind === "A") {
      [x, y] = [n[5]! + dx, n[6]! + dy];
      const tilt = n[0] === n[1] ? 0 : n[2]! + (Math.atan2(m[1], m[0]) * 180) / Math.PI;
      out += `A${round(n[0]! * sizeOf(m))} ${round(n[1]! * sizeOf(m))} ${round(tilt)} ${n[3]} ${n[4]} ${put(x, y)}`;
    } else {
      const points = [];
      for (let k = 0; k < n.length; k += 2) points.push(put(n[k]! + dx, n[k + 1]! + dy));
      [x, y] = [n[n.length - 2]! + dx, n[n.length - 1]! + dy];
      out += `${kind}${points.join(" ")}`;
      if (kind === "M") [startX, startY] = [x, y];
    }
  }
  for (const [, letter, rest] of d.matchAll(/([a-zA-Z])([^a-zA-Z]*)/g)) {
    const all = (rest!.match(/-?\d*\.?\d+/g) ?? []).map(Number);
    const kind = letter!.toUpperCase();
    const isRelative = letter !== kind;
    const takes = TAKES[kind]!;
    if (kind === "Z") {
      out += "Z";
      [x, y] = [startX, startY];
      continue;
    }
    if (!all.length || all.length % takes) throw new Error(`Not a path: ${d}`);
    for (let i = 0; i < all.length; i += takes) {
      const n = all.slice(i, i + takes);
      const [dx, dy] = isRelative ? [x, y] : [0, 0];
      segment(kind, n, dx, dy);
    }
  }
  return out;
}

const moveOf = ({ move, from: [x, y] = [0, 0], phase = 0 }: Raw, m: Matrix): Move => ({ kind: move!, x: +round(m[0] * x + m[2] * y + m[4]), y: +round(m[1] * x + m[3] * y + m[5]), phase });

export function draw(parts: Raw[], shapes: Shapes, m: Matrix = ONE, owner: Raw = {}): Piece[] {
  const all = parts.flatMap((p): Piece[] => {
    const at = p.at ? then(m, placed(p.at)) : m;
    const alpha = (p.alpha ?? 1) * (owner.alpha ?? 1);
    if (p.of) {
      const inside = draw(shapes[p.of]!, shapes, at, { ...p, alpha });
      return p.move ? inside.map((piece) => ({ ...piece, move: moveOf(p, m) })) : inside;
    }
    const own = (paint: string) => {
      if (paint === "own") return owner.own ?? "own";
      return paint === "other" ? owner.other! : paint;
    };
    const d = Array.from({ length: p.turns ?? 1 }, (_, i) => moved(p.d!, then(at, turned((i * (p.over ?? 360)) / (p.turns ?? 1))))).join("");
    return [{
      d, paint: own(p.fill ?? p.stroke!),
      ...(p.stroke && { stroke: +round(p.width! * sizeOf(at)) }),
      ...(alpha !== 1 && { alpha: +round(alpha) }),
      ...(p.fades && { fades: true as const }),
      ...(p.move && { move: moveOf(p, at) }),
    }];
  });
  // Those that go one after the other and are painted the same are a single one.
  return all.reduce<Piece[]>((list, piece) => {
    const last = list.at(-1);
    const same = last && JSON.stringify({ ...last, d: "" }) === JSON.stringify({ ...piece, d: "" }) && !piece.fades && !piece.alpha;
    if (same) list[list.length - 1] = { ...last, d: last.d + piece.d };
    else list.push(piece);
    return list;
  }, []);
}
