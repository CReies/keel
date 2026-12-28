import { createHash } from "node:crypto";
import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { addDays, today } from "../src/shared/lib/dates.ts";
import { broker, brokerCard, plugin, pluginCard } from "./files.ts";

const WEST = { id: "west", name: "West Bank", description: "Cuenta de ahorros", notices: [], products: [{ code: "west", name: "West Bank", kind: "bank", currency: "COP", known_as: ["west bank"] }] };

/** What the site of the made-up platform answers: only with its key, and only about DEMO. */
const priceOf = (path: string, key: string | undefined) => {
  if (key !== "Bearer made-up-token") return 401;
  return path.endsWith("/DEMO") ? { currency: "USD", prices: [{ date: addDays(today(), -1), price: "12.25" }] } : 404;
};

/**
 * An official list of plugins with made-up banks. `POST /publish?version=` puts out a new version of all of them, and
 * with `sites` also a platform that asks them for prices. It is those sites too.
 */
export async function startPlugins() {
  let version = "1.0.0";
  let sites: string[] = [];
  const files = () => {
    const banks = [{ id: "demo", version }, { ...WEST, version }].map((fields) => ({ name: `${fields.id}-${version}.keel`, file: plugin(fields), card: pluginCard(fields) }));
    const fields = { version, prices: { sites, example: "DEMO" } };
    return sites.length ? [...banks, { name: `demo-broker-${version}.keel`, file: broker(fields), card: brokerCard(fields) }] : banks;
  };
  const server = createServer((req, res) => {
    const url = new URL(req.url!, "http://localhost");
    if (req.method === "POST") {
      version = url.searchParams.get("version")!;
      sites = url.searchParams.get("sites")?.split(",") ?? [];
      res.end();
    } else if (url.pathname.startsWith("/prices.example.com/")) {
      const answer = priceOf(url.pathname, req.headers.authorization);
      if (typeof answer === "number") res.writeHead(answer).end();
      else res.end(JSON.stringify(answer));
    } else if (url.pathname === "/index.json") {
      const plugins = files().map(({ name, file, card }) => ({ ...card, file: name, sha256: createHash("sha256").update(file).digest("hex") }));
      res.end(JSON.stringify({ plugins }));
    } else {
      const found = files().find((f) => url.pathname === `/${f.name}`);
      res.writeHead(found ? 200 : 404).end(found?.file);
    }
  });
  await new Promise<void>((ready) => server.listen(0, "127.0.0.1", ready));
  return { url: `http://127.0.0.1:${(server.address() as AddressInfo).port}`, close: () => server.close() };
}
