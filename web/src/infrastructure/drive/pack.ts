/** Several changes in a file, each one after its size. */
export function join(parts: Uint8Array[]): Uint8Array<ArrayBuffer> {
  const all = new Uint8Array(parts.reduce((n, p) => n + 4 + p.length, 0));
  const view = new DataView(all.buffer);
  let at = 0;
  for (const p of parts) {
    view.setUint32(at, p.length);
    all.set(p, at + 4);
    at += 4 + p.length;
  }
  return all;
}

export function split(all: Uint8Array): Uint8Array[] {
  const view = new DataView(all.buffer, all.byteOffset, all.byteLength);
  const parts: Uint8Array[] = [];
  for (let at = 0; at < all.length; ) {
    if (at + 4 > all.length) throw new Error("damaged");
    const end = at + 4 + view.getUint32(at);
    if (end > all.length) throw new Error("damaged");
    parts.push(all.slice(at + 4, end));
    at = end;
  }
  return parts;
}
