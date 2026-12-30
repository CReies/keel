/**
 * Takes the place of `@playwright/test` in the tests of both editions (see `tsconfig.json` beside it): what they ask
 * the server, here they ask the Keel of the page.
 */
import { readdirSync } from "node:fs";
import { join } from "node:path";
import { test as base, type APIRequestContext, type Page } from "./playwright.mjs";
import { seed } from "../data.ts";

export * from "./playwright.mjs";

const KEEL = `/assets/${readdirSync(join(import.meta.dirname, "../../dist-local/assets")).find((f) => /^keel-[^.]+\.js$/.test(f))}`;

type Options = { data?: unknown; multipart?: Record<string, unknown> };
type FilePart = { name: string; mimeType: string; buffer: Buffer };

function requestOf(page: Page) {
  async function ask(method: string, path: string, { data, multipart }: Options = {}) {
    if (!page.url().startsWith("http")) await page.goto("/ajustes");
    const parts = Object.entries(multipart ?? {}).map(([name, v]) => {
      const file = v as FilePart;
      return Buffer.isBuffer(file?.buffer) ? { name, file: file.name, type: file.mimeType, bytes: [...file.buffer] } : { name, text: String(v) };
    });
    const answer = await page.evaluate(
      async ({ from, method, path, json, parts }) => {
        const all: unknown[] = Object.values(await import(from));
        const send = all.find((f) => typeof f === "function" && String(f).includes("/api/session")) as (path: string, d: object) => Promise<Response>;
        const form = new FormData();
        for (const p of parts) form.append(p.name, "bytes" in p ? new File([new Uint8Array(p.bytes!)], p.file!, { type: p.type! }) : p.text!);
        const r = await send(path, { method, ...(parts.length ? { body: form } : json !== undefined && { body: json }) });
        return { status: r.status, headers: Object.fromEntries(r.headers), bytes: [...new Uint8Array(await r.arrayBuffer())] };
      },
      { from: KEEL, method, path, json: data === undefined ? undefined : JSON.stringify(data), parts },
    );
    const body = Buffer.from(answer.bytes);
    return {
      status: () => answer.status, ok: () => answer.status < 400, headers: () => answer.headers, url: () => path,
      body: async () => body, text: async () => body.toString(), json: async () => JSON.parse(body.toString()) as unknown,
    };
  }
  const by = (method: string) => (path: string, d?: Options) => ask(method, path, d);
  return { get: by("GET"), post: by("POST"), put: by("PUT"), delete: by("DELETE") } as unknown as APIRequestContext;
}

/** Each test has its own browser, so also its own data: the ones that the setup leaves in the server. */
export const test = base.extend<object>({
  page: async ({ page }, give) => {
    const request = requestOf(page);
    Object.defineProperty(page, "request", { value: request });
    await seed(request);
    await give(page);
  },
});
