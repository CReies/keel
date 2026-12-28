import { createHash } from "node:crypto";
import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { plugin, pluginCard } from "./files.ts";

const WEST = { id: "west", name: "West Bank", description: "Cuenta de ahorros", notices: [], products: [{ code: "west", name: "West Bank", kind: "bank", currency: "COP", known_as: ["west bank"] }] };

/** An official list of plugins with made-up banks. `POST /publish?version=` puts out a new version of all of them. */
export async function startPlugins() {
  let version = "1.0.0";
  const files = () => [{ id: "demo", version }, { ...WEST, version }].map((fields) => ({ name: `${fields.id}-${version}.keel`, file: plugin(fields), fields }));
  const server = createServer((req, res) => {
    const url = new URL(req.url!, "http://localhost");
    if (req.method === "POST") {
      version = url.searchParams.get("version")!;
      res.end();
    } else if (url.pathname === "/index.json") {
      const plugins = files().map(({ name, file, fields }) => ({ ...pluginCard(fields), file: name, sha256: createHash("sha256").update(file).digest("hex") }));
      res.end(JSON.stringify({ plugins }));
    } else {
      const found = files().find((f) => url.pathname === `/${f.name}`);
      res.writeHead(found ? 200 : 404).end(found?.file);
    }
  });
  await new Promise<void>((ready) => server.listen(0, "127.0.0.1", ready));
  return { url: `http://127.0.0.1:${(server.address() as AddressInfo).port}`, close: () => server.close() };
}
