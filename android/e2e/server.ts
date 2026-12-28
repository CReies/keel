import { spawn } from "node:child_process";
import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { plugin } from "../../web/e2e/files.ts";
import { startModel } from "../../web/e2e/model.ts";
import { startPlugins } from "../../web/e2e/plugins.ts";
import { addDays, today } from "../../web/src/shared/lib/dates.ts";
import { newId } from "../../web/src/shared/lib/id.ts";

/**
 * A Keel with made-up data for the tests of the app: `node android/e2e/server.ts target/release/keel`.
 * The emulator reaches it at http://10.0.2.2:8787. It runs until it is killed.
 */
const PORT = "8787";
const PASSWORD = "a made-up password";
const url = `http://127.0.0.1:${PORT}/api`;
const model = await startModel();
const plugins = await startPlugins();
const data = mkdtempSync(join(tmpdir(), "keel-android-"));
const server = spawn(process.argv[2]!, {
  env: { ...process.env, KEEL_DATA: data, KEEL_WEB: data, KEEL_PRICES: "off", KEEL_PLUGINS: plugins.url, KEEL_PLUGIN_SITES: plugins.url, KEEL_PROVIDERS: model.url, KEEL_DISCORD: "off", KEEL_PORT: PORT, NO_COLOR: "1" },
});
server.on("exit", (code) => process.exit(code ?? 1));
process.on("SIGTERM", () => server.kill());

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
async function account(name: string, balance: number, currency = "COP", charges_gmf = false, kind = "bank") {
  const id = newId();
  await send("POST", "/accounts", { id, name, currency, charges_gmf, kind, opening_balance: balance * 100, opening_date: addDays(today(), -70) });
  return id;
}
const record = (days: number, description: string, amount: number, account_id: string, category_id: string | null, extra: object = {}) =>
  send("POST", "/transactions", {
    id: newId(), date: addDays(today(), -days), kind: "expense", account_id, to_account_id: null, amount: amount * 100, to_amount: null,
    category_id, description, note: "", tags: [], charges_gmf: false, ...extra,
  });

await send("POST", "/setup", { code, password: PASSWORD });
const installed = await fetch(`${url}/plugins/file`, { method: "POST", headers: { cookie }, body: new Uint8Array(plugin()) });
if (!installed.ok) throw new Error(await installed.text());
const wallet = await account("Wallet", 595_000);
const bank = await account("North Bank", 6_200_000, "COP", true);
const south = await account("South Bank", 5_000_000);
await account("Dollars", 320, "USD");
// Two months before, for the charts. The wallet keeps having the most expenses: that is the account the form offers.
await record(34, "Rent", 1_450_000, south, "vivienda");
await record(37, "Groceries", 380_000, bank, "mercado");
await record(41, "Concert", 160_000, bank, "entretenimiento");
await record(63, "Rent", 1_450_000, south, "vivienda");
await record(66, "Flights", 890_000, south, "viajes");
await record(38, "Payroll", 4_300_000, bank, "ingresos", { kind: "income" });
await record(67, "Payroll", 4_100_000, bank, "ingresos", { kind: "income" });
await record(14, "Café", 9_800, wallet, "comida");
await record(9, "Pharmacy", 41_700, wallet, "salud");
await record(8, "Payroll", 4_300_000, bank, "ingresos", { kind: "income" });
await record(4, "", 200_000, bank, null, { kind: "transfer", to_account_id: wallet, charges_gmf: true });
await record(2, "Weekly groceries", 412_300, bank, "mercado");
await record(0, "Electricity", 95_000, wallet, "servicios");
await record(1, "Taxi", 18_500, wallet, "transporte");
// A card whose minimum is due tomorrow, and what repeats. The amounts of the wallet do not change: the tests count on them.
const card = await account("Rainbow Card", 0, "COP", false, "card");
const cutoff = addDays(today(), -5);
await send("PUT", `/cards/${card}`, {
  version: 0, credit_limit: 5_000_000_00, last4: "4321",
  terms: {
    cutoff_day: Number(cutoff.slice(8)), includes_cutoff_day: true, payment: { rule: "days_after", value: 6 }, monthly_fee: 0, interest_method: "monthly",
    defers_first_interest: false, charges_payment_day: false, excess: "last_installments", truncates_installments: false, alternative_percent: null,
  },
  rates: { purchase: [{ from: "2000-01-01", annual: "25.5" }], advance: [], late: [{ from: "2000-01-01", annual: "27" }] },
});
const installments = (n: number) => ({ card: { nature: "purchase", installments: n, with_interest: n > 1, annual_rate: null, target_id: null } });
await record(12, "Headphones", 120_000, card, "compras", installments(1));
await record(20, "Laptop", 2_400_000, card, "compras", installments(12));
await record(2, "Shoes", 240_000, card, "compras", installments(3));
const schedule = (name: string, amount: number, start: number, extra: object = {}) => {
  const id = newId();
  return send("POST", "/schedules", {
    id, name, kind: "expense", account_id: bank, to_account_id: null, category_id: null, charges_gmf: false, subscription: false, automatic: false, amount: amount * 100,
    recurrence: { start: addDays(today(), start), unit: "month", every: 1, month_end: false, until: null }, ...extra,
  }).then(() => id);
};
await schedule("Internet", 89_900, 0, { category_id: "internet" });
await schedule("Gym", 75_000, 4, { category_id: "salud" });
await schedule("Movies club", 38_900, 3, { account_id: card, category_id: "suscripciones-y-celular", subscription: true, automatic: true });
await schedule("Payroll", 4_300_000, 9, { kind: "income", category_id: "ingresos" });
await schedule("Savings", 300_000, 6, { kind: "transfer", to_account_id: south, automatic: true });
await send("PUT", "/assistant", {
  provider: "compatible", url: model.url, model: "made-up", key: "made-up-key", reads_images: true,
  price: { input: 100_000, cached: 10_000, output: 500_000 },
  voice: { url: model.url, model: "listener", price: 4_500 }, monthly_limit: 5_000_000, keep_days: null, accepted: true,
});
// Four eggs were already found: with one more, somebody comes out.
await send("PUT", "/look", { changes: [{ key: "eggs", value: { theme: "4" }, ago: 0 }] });
await fetch(`${model.url}/heard`, { method: "POST", body: JSON.stringify({ text: "Coffee 6500 from Wallet" }) });
console.log("SEEDED");
