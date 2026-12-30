import type { Page } from "@playwright/test";
import { readFileSync } from "node:fs";
import { extname, join } from "node:path";

const KINDS: Record<string, string> = { ".js": "text/javascript", ".wasm": "application/wasm" };

/** An empty page in `/<folder>/`, next to the worker of that folder and to the Keel of the browser. */
export async function serveWorker(page: Page, folder: string) {
  await page.route(`**/${folder}/**`, (r) => {
    const file = new URL(r.request().url()).pathname.split("/").pop()!;
    if (!file) return r.fulfill({ contentType: "text/html", body: "<!doctype html><title>Worker</title>" });
    const from = file === "worker.js" ? join(import.meta.dirname, folder) : join(import.meta.dirname, "../../wasm");
    return r.fulfill({ contentType: KINDS[extname(file)]!, body: readFileSync(join(from, file)) });
  });
  await page.goto(`/${folder}/`);
}
