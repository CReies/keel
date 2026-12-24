import { LockedPdf, createReader } from "./pdf.ts";

/**
 * The same reader inside the Android app, in a page without screen or network. The app hands over each file
 * and receives its lines: nothing else goes in or out.
 */
declare const Keel: { ready(): void; done(id: string, result: string): void };

const reader = createReader();

async function read(id: string, password: string | null) {
  let result;
  try {
    const data = new Uint8Array(await (await fetch(`/file/${id}`)).arrayBuffer());
    result = { lines: await reader.read(data, password ?? undefined) };
  } catch (e) {
    result = e instanceof LockedPdf ? { locked: true } : { broken: true };
  }
  Keel.done(id, JSON.stringify(result));
}

Object.assign(window, { read });
Keel.ready();
