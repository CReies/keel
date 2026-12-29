import type { StatementText } from "../../../api/types/import/StatementText";

export interface Pdf {
  name: string;
  data: Uint8Array;
}

export interface LoadedFiles {
  actual: File | null;
  csv: { name: string; text: string }[];
  texts: StatementText[];
  /** They ask for a password. */
  locked: Pdf[];
  /** Not a PDF, a CSV or an Actual copy, or they are damaged. */
  unrecognized: string[];
}

const MAX_PDF_SIZE = 25_000_000;
const hasExtension = (name: string, extension: string) => name.toLowerCase().endsWith(extension);

function encodingOf(data: Uint8Array): string {
  if (data[0] === 0xff && data[1] === 0xfe) return "utf-16le";
  if (data[0] === 0xfe && data[1] === 0xff) return "utf-16be";
  try {
    new TextDecoder("utf-8", { fatal: true }).decode(data);
    return "utf-8";
  } catch {
    return "windows-1252";
  }
}

/** Banks export in UTF-8 or in the old Windows encoding, and Excel also in UTF-16. An accent apart from its letter is joined to it. */
export function decode(file: ArrayBuffer | Uint8Array): string {
  const data = new Uint8Array(file);
  return new TextDecoder(encodingOf(data)).decode(data).normalize("NFC");
}

/** The CSV that Cashew exports has its own columns for the categories. */
export const isCashew = (text: string) => /^\ufeff?[^\n]*\bcategory name,subcategory name\b/.test(text);

async function readArchive(a: File, loaded: LoadedFiles, pdfs: Pdf[]) {
  const { unzipSync } = await import("fflate");
  try {
    const names: string[] = [];
    const data = new Uint8Array(await a.arrayBuffer());
    unzipSync(data, { filter: (f) => (names.push(f.name), false) });
    if (names.includes("db.sqlite")) {
      loaded.actual = a;
      return;
    }
    const inner = unzipSync(data, { filter: (f) => hasExtension(f.name, ".pdf") && f.originalSize <= MAX_PDF_SIZE });
    for (const [name, content] of Object.entries(inner)) pdfs.push({ name, data: content });
    if (!Object.keys(inner).length) loaded.unrecognized.push(a.name);
  } catch {
    loaded.unrecognized.push(a.name);
  }
}

/** Recognizes each file by its content and extracts the text of the PDFs on this device. */
export async function readFiles(files: File[], onProgress: (done: number, total: number) => void): Promise<LoadedFiles> {
  const loaded: LoadedFiles = { actual: null, csv: [], texts: [], locked: [], unrecognized: [] };
  const pdfs: Pdf[] = [];
  for (const a of files) {
    if (hasExtension(a.name, ".zip")) {
      await readArchive(a, loaded, pdfs);
    } else if (hasExtension(a.name, ".pdf")) pdfs.push({ name: a.name, data: new Uint8Array(await a.arrayBuffer()) });
    else if (hasExtension(a.name, ".csv") || hasExtension(a.name, ".txt")) loaded.csv.push({ name: a.name, text: decode(await a.arrayBuffer()) });
    else loaded.unrecognized.push(a.name);
  }
  await readPdfs(pdfs, loaded, undefined, onProgress);
  return loaded;
}

/** Adds the text of the PDFs to `loaded`. Those asking for another password stay in `locked`. */
export async function readPdfs(pdfs: Pdf[], loaded: LoadedFiles, password: string | undefined, onProgress: (done: number, total: number) => void) {
  if (!pdfs.length) return;
  const { LockedPdf, createReader } = await import("./pdf/pdf.ts");
  const reader = createReader();
  async function addText(p: Pdf) {
    try {
      loaded.texts.push({ file: p.name, lines: await reader.read(p.data, password) });
    } catch (e) {
      if (e instanceof LockedPdf) loaded.locked.push(p);
      else loaded.unrecognized.push(p.name);
    }
  }

  try {
    for (const [i, p] of pdfs.entries()) {
      onProgress(i, pdfs.length);
      await addText(p);
    }
  } finally {
    reader.close();
  }
}
