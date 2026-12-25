/**
 * Fills an empty Keel with made-up transactions and measures how long the pages take.
 * Usage: node e2e/volume.ts http://127.0.0.1:8080 CODE [transactions]. The code is the first-use one.
 */
import { chromium, devices, request, type APIRequestContext, type Locator, type Page } from "@playwright/test";
import { addDays, today } from "../src/shared/lib/dates.ts";
import { newId } from "../src/shared/lib/id.ts";
import { PASSWORD, configureCard, createAccount, createCdt, createGoal, createLoan, createSchedule, createStock, setBudget } from "./data.ts";

const [baseURL, code, wanted = "10000"] = process.argv.slice(2);
if (!baseURL || !code) throw new Error("Usage: node e2e/volume.ts URL CODE [transactions]");
const total = Number(wanted);
const YEARS = 3;

const seconds = (since: number) => ((performance.now() - since) / 1000).toFixed(1);
/** Always the same numbers, to compare one run with another. */
let state = 20270315;
const random = (n: number) => {
  state = (Math.imul(state, 1103515245) + 12345) & 0x7fffffff;
  return Math.floor((state / 0x80000000) * n);
};

async function fill(api: APIRequestContext) {
  const north = await createAccount(api, "North Bank", 9_000_000, "COP", true);
  const south = await createAccount(api, "South Bank", 4_000_000);
  const wallet = await createAccount(api, "West Wallet", 900_000);
  const cash = await createAccount(api, "Cash box", 300_000);
  const dollars = await createAccount(api, "Dollars", 1_500, "USD");
  const cards = [await createAccount(api, "Blue Card", 0, "COP", false, "card"), await createAccount(api, "Green Card", 0, "COP", false, "card")];
  for (const id of cards) await configureCard(api, id, 9_000_000, { rate: "25" });
  const everyday = [north, south, wallet, cash];
  const categories = ["comida", "mercado", "transporte", "servicios", "compras", "salud", "mascotas", "entretenimiento", "educacion", "viajes"];
  const shops = ["Bakery", "Corner store", "Taxi", "Pharmacy", "Cinema", "Hardware store", "Bookshop", "Pet shop", "Market", "Café"];

  const base = { to_account_id: null, to_amount: null, category_id: null, note: "", tags: [] as string[], charges_gmf: false };
  const one = (i: number) => {
    const id = newId();
    const date = addDays(today(), -Math.floor((i * YEARS * 365) / total));
    const kind = random(100);
    const shop = random(shops.length);
    const from = everyday[random(everyday.length)]!;
    if (kind < 6) return { ...base, id, date, kind: "income", account_id: from, amount: (500_000 + random(3_000_000)) * 100, category_id: "ingresos", description: "Payroll" };
    if (kind < 12) return { ...base, id, date, kind: "transfer", account_id: north, to_account_id: south, amount: (20_000 + random(400_000)) * 100, description: "", charges_gmf: true };
    if (kind < 14) return { ...base, id, date, kind: "expense", account_id: dollars, amount: 100 + random(2_000), category_id: "compras", description: "Online store" };
    const spent = { ...base, id, date, kind: "expense", amount: (3_000 + random(90_000)) * 100, category_id: categories[shop]!, description: `${shops[shop]} ${random(40)}`, tags: random(10) ? [] : ["trip"] };
    if (kind < 16) return { ...base, id, date, kind: "transfer", account_id: north, to_account_id: cards[random(2)]!, amount: (200_000 + random(900_000)) * 100, description: "Card payment" };
    if (kind < 40)
      return { ...spent, account_id: cards[random(2)]!, card: { nature: "purchase", installments: [1, 1, 1, 3, 12][random(5)]!, with_interest: random(2) === 0, annual_rate: null, target_id: null } };
    return { ...spent, account_id: from };
  };
  let next = 0;
  const send = async () => {
    while (next < total) {
      const r = await api.post("/api/transactions", { data: one(next++) });
      if (!r.ok()) throw new Error(await r.text());
    }
  };
  // The server writes one at a time: this only saves the wait between requests.
  await Promise.all(Array.from({ length: 6 }, send));

  for (let i = 0; i < 12; i++) await createSchedule(api, i % 3 ? north : cards[0]!, `Subscription ${i}`, 20_000 + i * 5_000, { start: addDays(today(), i + 1), automatic: true, subscription: true });
  for (let i = 0; i < 3; i++) await createCdt(api, `Term deposits ${i}`, `Deposit ${i}`, 2_000_000, addDays(today(), -200 + i), addDays(today(), 160 + i));
  for (let i = 0; i < 3; i++) await createStock(api, `Broker ${i}`, `Stock ${i}`, "10.5", 1_000_000);
  await createGoal(api, "Trip", 8_000_000, { [south]: "20" }, addDays(today(), 200));
  await createGoal(api, "Laptop", 5_000_000, { [wallet]: "30" });
  for (const c of categories.slice(0, 5)) await setBudget(api, c, 900_000);
  await createLoan(api, "Bank loan", "borrowed", 3_000_000, { annual: "20" });
}

/** From opening the address with nothing cached until the last figure is on the screen. */
async function open(page: Page, path: string, ready: (page: Page) => Locator[]): Promise<number> {
  const since = performance.now();
  await page.goto(path, { waitUntil: "commit" });
  await Promise.all(ready(page).map((l) => l.first().waitFor()));
  return performance.now() - since;
}

const api = await request.newContext({ baseURL });
const setup = await api.post("/api/setup", { data: { code, password: PASSWORD } });
if (!setup.ok()) throw new Error(await setup.text());
let since = performance.now();
await fill(api);
console.log(`Filled with ${total} transactions in ${seconds(since)} s`);

for (const path of ["/accounts", "/summary", "/trends", "/calendar?from=" + today() + "&to=" + addDays(today(), 15), "/goals", "/budgets?month=" + today(), "/cards", "/suggestions", "/investments", "/transactions?limit=200", "/transactions?text=market", "/transactions/export"]) {
  const times: number[] = [];
  for (let i = 0; i < 7; i++) {
    since = performance.now();
    const r = await api.get(`/api${path}`);
    await r.body();
    if (!r.ok()) throw new Error(`${path}: ${await r.text()}`);
    times.push(performance.now() - since);
  }
  times.sort((a, b) => a - b);
  console.log(`${path.padEnd(48)} median ${times[3]!.toFixed(0).padStart(5)} ms   worst ${times[6]!.toFixed(0).padStart(5)} ms`);
}

const browser = await chromium.launch();
for (const [name, device] of [["phone", devices["Pixel 7"]], ["computer", devices["Desktop Chrome"]]] as const) {
  const pages: [string, (page: Page) => Locator[]][] = [
    ["/", (p) => [p.locator(".grand-total"), p.locator(".soon .agenda-row"), p.locator(".month .category-bar"), p.getByRole("slider", { name: "Mes de ingresos y gastos" })]],
    ["/movimientos", (p) => [p.getByRole("button", { name: /Bakery|Taxi|Market|Café|Cinema/ })]],
    ["/tarjetas", (p) => [p.getByText("Blue Card")]],
  ];
  for (const [path, ready] of pages) {
    const times: number[] = [];
    for (let i = 0; i < 5; i++) {
      const context = await browser.newContext({ ...device, baseURL, locale: "es-CO", timezoneId: "America/Bogota", storageState: await api.storageState() });
      times.push(await open(await context.newPage(), path, ready));
      await context.close();
    }
    times.sort((a, b) => a - b);
    console.log(`${name} ${path}`.padEnd(48), `median ${times[2]!.toFixed(0).padStart(5)} ms   worst ${times[4]!.toFixed(0).padStart(5)} ms`);
  }
}
await browser.close();
await api.dispose();
