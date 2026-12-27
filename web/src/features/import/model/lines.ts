/** Piece of text with its position, as pdf.js delivers it. */
export interface Chunk {
  str: string;
  /** Matrix of six values: the last two are the position. */
  transform: number[];
  width: number;
  height: number;
}

const MIN_LINE_GAP = 3;

/** Rebuilds the lines of a page: top to bottom and left to right. */
export function toLines(chunks: Chunk[]): string[] {
  const visible = chunks
    // Rotated text is side stamps, not lines.
    .filter((t) => t.str.trim() && !t.transform[1] && !t.transform[2])
    .map((t) => ({ text: t.str, x: t.transform[4]!, y: t.transform[5]!, width: t.width, height: t.height || Math.abs(t.transform[3]!) }))
    .sort((a, b) => b.y - a.y || a.x - b.x);
  const lines: (typeof visible)[] = [];
  let y = Infinity;
  for (const t of visible) {
    if (y - t.y > MIN_LINE_GAP) lines.push([]);
    y = t.y;
    lines.at(-1)!.push(t);
  }
  return lines.map((r) => {
    let line = "";
    let end = -Infinity;
    for (const t of r.sort((a, b) => a.x - b.x)) {
      if (line && t.x - end > t.height * 0.15) line += " ";
      line += t.text;
      end = t.x + t.width;
    }
    // Some PDFs write the accents apart from their letters.
    return line.replace(/\s+/g, " ").trim().normalize("NFC");
  });
}
