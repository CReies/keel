/**
 * Prints the text of a PDF as Keel gives it to a plugin: `pnpm --silent pdf-text statement.pdf > statement.txt`. For
 * whoever makes one. Nothing leaves this computer. If it has a password, it goes in `PDF_PASSWORD`.
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { PasswordException, getDocument } from "pdfjs-dist/legacy/build/pdf.mjs";
import { toLines, type Chunk } from "../src/features/import/model/lines.ts";

async function read(path: string, password?: string): Promise<string[]> {
  const task = getDocument({ data: new Uint8Array(readFileSync(path)), verbosity: 0, ...(password && { password }) });
  try {
    const pdf = await task.promise;
    const lines: string[] = [];
    for (let i = 1; i <= pdf.numPages; i++) {
      const { items } = await (await pdf.getPage(i)).getTextContent();
      lines.push(...toLines(items.filter((t): t is typeof t & Chunk => "str" in t)));
    }
    return lines;
  } finally {
    await task.destroy();
  }
}

const file = process.argv[2];
if (!file) throw new Error("Say which PDF: pnpm --silent pdf-text statement.pdf");
try {
  // pnpm runs this in `web`, whatever folder it was called from.
  const lines = await read(resolve(process.env["INIT_CWD"] ?? "", file), process.env["PDF_PASSWORD"]);
  if (!lines.length) throw new Error("It has no text: it may be a scanned picture");
  console.log(lines.join("\n"));
} catch (e) {
  if (!(e instanceof PasswordException)) throw e;
  console.error("It has a password, or it is not that one: put it in PDF_PASSWORD");
  process.exitCode = 1;
}
