import { spawn } from "node:child_process";
import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { startModel } from "../../web/e2e/model.ts";
import { addDays, today } from "../../web/src/shared/dates.ts";
import { newId } from "../../web/src/shared/id.ts";

/**
 * A Keel with made-up data for the tests of the app: `node android/e2e/server.ts target/release/keel`.
 * The emulator reaches it at http://10.0.2.2:8787. It runs until it is killed.
 */
const PORT = "8787";
const PASSWORD = "a made-up password";
const url = `http://127.0.0.1:${PORT}/api`;
const model = await startModel();
const data = mkdtempSync(join(tmpdir(), "keel-android-"));
const server = spawn(process.argv[2]!, {
  env: { ...process.env, KEEL_DATA: data, KEEL_WEB: data, KEEL_PRICES: "off", KEEL_PROVIDERS: model.url, KEEL_DISCORD: "off", KEEL_PORT: PORT, NO_COLOR: "1" },
});
server.on("exit", (code) => process.exit(code ?? 1));

const code = await new Promise<string>((resolve) => {
  let output = "";
  const read = (t: Buffer) => {
    process.stdout.write(t);
    output += t.toString();
    const found = /password: ([0-9a-f]+)/.exec(output)?.[1];
    if (found && output.includes("is ready")) resolve(found);
  };
  server.stdout.on("data", read);
  server.stderr.on("data", read);
});

let cookie = "";
async function send<T = { id: string }>(method: string, path: string, body: unknown): Promise<T> {
  const r = await fetch(url + path, { method, headers: { "content-type": "application/json", cookie }, body: JSON.stringify(body) });
  if (!r.ok) throw new Error(`${path}: ${r.status} ${await r.text()}`);
  cookie = r.headers.get("set-cookie")?.split(";")[0] ?? cookie;
  const text = await r.text();
  return text ? JSON.parse(text) : (null as T);
}
async function account(name: string, balance: number, currency = "COP", charges_gmf = false) {
  const id = newId();
  await send("POST", "/accounts", { id, name, currency, charges_gmf, kind: "bank", opening_balance: balance * 100, opening_date: addDays(today(), -70) });
  return id;
}
const record = (days: number, description: string, amount: number, account_id: string, category_id: string | null, extra: object = {}) =>
  send("POST", "/transactions", {
    id: newId(), date: addDays(today(), -days), kind: "expense", account_id, to_account_id: null, amount: amount * 100, to_amount: null,
    category_id, description, note: "", tags: [], charges_gmf: false, ...extra,
  });

await send("POST", "/setup", { code, password: PASSWORD });
const wallet = await account("Wallet", 595_000);
const bank = await account("North Bank", 6_200_000, "COP", true);
await account("Dollars", 320, "USD");
// Two months before, for the charts. The last one recorded is of the wallet: the form offers that account.
for (const [days, description, amount, category] of [
  [34, "Rent", 1_450_000, "vivienda"], [37, "Groceries", 380_000, "mercado"], [41, "Concert", 160_000, "entretenimiento"], [45, "Vet", 120_000, "mascotas"],
  [63, "Rent", 1_450_000, "vivienda"], [66, "Flights", 890_000, "viajes"], [68, "Groceries", 290_000, "mercado"],
] as const) await record(days, description, amount, bank, category);
await record(38, "Payroll", 4_300_000, bank, "ingresos", { kind: "income" });
await record(67, "Payroll", 4_100_000, bank, "ingresos", { kind: "income" });
await record(14, "Café", 9_800, wallet, "comida");
await record(9, "Pharmacy", 41_700, wallet, "salud");
await record(8, "Payroll", 4_300_000, bank, "ingresos", { kind: "income" });
await record(4, "", 200_000, bank, null, { kind: "transfer", to_account_id: wallet, charges_gmf: true });
await record(2, "Weekly groceries", 412_300, bank, "mercado");
await record(0, "Electricity", 95_000, wallet, "servicios");
await record(1, "Taxi", 18_500, wallet, "transporte");
await send("PUT", "/assistant", {
  provider: "compatible", url: model.url, model: "made-up", key: "made-up-key", reads_images: true,
  price: { input: 100_000, cached: 10_000, output: 500_000 },
  voice: { url: model.url, model: "listener", price: 4_500 }, monthly_limit: 5_000_000, keep_days: null, accepted: true,
});
await fetch(`${model.url}/heard`, { method: "POST", body: JSON.stringify({ text: "Coffee 6500 from Wallet" }) });
console.log("SEEDED");
