import { GlobalWorkerOptions, PDFWorker, PasswordException, getDocument } from "pdfjs-dist/legacy/build/pdf.mjs";
import workerUrl from "pdfjs-dist/legacy/build/pdf.worker.min.mjs?url";
import { toLines, type Chunk } from "../../model/lines.ts";

GlobalWorkerOptions.workerSrc = workerUrl;

export class LockedPdf extends Error {}

/** A single separate process reads all the PDFs without freezing the screen. */
export function createReader() {
  const worker = new PDFWorker();
  return {
    async read(data: Uint8Array, password?: string): Promise<string[]> {
      // pdf.js keeps the data it receives: it is handed a copy.
      const task = getDocument({ data: data.slice(), worker, verbosity: 0, ...(password && { password }) });
      try {
        const pdf = await task.promise;
        const lines: string[] = [];
        for (let i = 1; i <= pdf.numPages; i++) {
          const { items } = await (await pdf.getPage(i)).getTextContent();
          lines.push(...toLines(items.filter((t): t is typeof t & Chunk => "str" in t)));
        }
        return lines;
      } catch (e) {
        if (e instanceof PasswordException) throw new LockedPdf();
        throw e;
      } finally {
        await task.destroy();
      }
    },
    close: () => worker.destroy(),
  };
}
