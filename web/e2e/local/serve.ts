import { createReadStream, existsSync } from "node:fs";
import { createServer } from "node:http";
import { extname, join, normalize } from "node:path";

const KINDS: Record<string, string> = { ".html": "text/html", ".js": "text/javascript", ".mjs": "text/javascript", ".css": "text/css", ".svg": "image/svg+xml", ".png": "image/png", ".woff2": "font/woff2", ".wasm": "application/wasm", ".webmanifest": "application/manifest+json", ".txt": "text/plain" };

/** Only files, like GitHub Pages: any other address is the page itself. There is no API, and asking for it is an error. */
export default async function () {
  const dist = join(import.meta.dirname, "../../dist-local");
  const server = createServer((q, a) => {
    const path = normalize(new URL(q.url!, "http://local").pathname);
    if (path.startsWith("/api")) return void a.writeHead(500).end();
    const file = extname(path) && existsSync(join(dist, path)) ? path : "/index.html";
    a.writeHead(200, { "content-type": KINDS[extname(file)] ?? "application/octet-stream" });
    createReadStream(join(dist, file)).pipe(a);
  });
  await new Promise<void>((f) => server.listen(4790, "127.0.0.1", f));
  return () => void server.close();
}
