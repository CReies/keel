import { expect, test } from "@playwright/test";
import { idOf } from "./devices/act.ts";
import { Device, Folder } from "./devices/device.ts";

const HOUR = 3600e3;
const START = 1_805_122_800_000; // March 15, 2027

// It would record every copy that goes by.
test.use({ trace: "off" });

const [bank, card] = [idOf("bank"), idOf("card")];
const account = { name: "North Bank", currency: "COP", charges_gmf: true, kind: "bank", opening_balance: 900_000_000, opening_date: "2026-10-01" };
const tx = { kind: "expense", account_id: bank, to_account_id: null, to_amount: null, category_id: "comida", note: "", tags: [], charges_gmf: false };
const terms = {
  cutoff_day: 10, includes_cutoff_day: true, payment: { rule: "day_of_month", value: 5 }, monthly_fee: 0, interest_method: "monthly",
  defers_first_interest: false, charges_payment_day: false, excess: "last_installments", truncates_installments: false, alternative_percent: null,
};
const row = (date: string, amount: number, description: string) => ({ date, amount, description });
const reading = {
  file: "a.csv",
  readings: [{ account_id: bank, product: null, rows: [row("2027-03-02", -5000, "STORE"), row("2027-03-03", -300, "CAFE"), row("2027-03-03", -300, "CAFE")], cutoffs: [] }],
};

type Step = [method: string, path: string, body?: object];

/** One device does it and the other only hears about it, taking turns. */
async function inTurns(a: Device, b: Device, steps: Step[]) {
  for (const [i, [method, path, body]] of steps.entries()) {
    const [does, hears] = i % 2 ? [b, a] : [a, b];
    for (const d of [a, b]) d.now += HOUR;
    const said = await does.ask(method, path, body);
    expect(said.ok, `${method} ${path}: ${JSON.stringify(said.body)}`).toBe(true);
    await does.upload();
    expect(await hears.download(), path).toBe(0);
    expect(await hears.dump(), path).toEqual(await does.dump());
  }
}

const two = async (browser: Parameters<typeof Device.start>[0]) => {
  const folder = new Folder();
  return (await Promise.all(["a", "b"].map((n) => Device.start(browser, n, folder, START)))) as [Device, Device];
};

test("a card, with its purchases and its interest", async ({ browser }) => {
  const [a, b] = await two(browser);
  const purchase = (name: string, date: string) => ({
    ...tx, id: idOf(name), account_id: card, amount: 60_000_000, date, description: name,
    card: { nature: "purchase", installments: 2, with_interest: true, annual_rate: null, target_id: null },
  });
  await inTurns(a, b, [
    ["POST", "/accounts", { ...account, id: bank }],
    ["POST", "/accounts", { ...account, id: card, name: "Card", kind: "card", charges_gmf: false, opening_balance: 0 }],
    ["PUT", `/cards/${card}`, { version: 0, credit_limit: 500_000_000, last4: "1234", terms, rates: { purchase: [{ from: "2027-01-01", annual: "25" }], advance: [], late: [] } }],
    ["POST", "/transactions", purchase("Bicycle", "2027-02-03")],
    ["POST", "/transactions", purchase("Desk", "2027-03-05")],
    ["POST", `/cards/${card}/statements/2027-02-10/costs`],
  ]);
  await Promise.all([a, b].map((d) => d.close()));
});

test("what was imported, undone, and the region and the language", async ({ browser }) => {
  const [a, b] = await two(browser);
  await inTurns(a, b, [
    ["POST", "/accounts", { ...account, id: bank }],
    ["POST", "/transactions", { ...tx, id: idOf("store"), amount: 5000, date: "2027-03-01", description: "Store" }],
    ["POST", "/imports/reading", reading],
    ["PUT", "/language", { language: "de" }],
  ]);
  const [last] = await b.read<{ id: string }[]>("/imports");
  await inTurns(a, b, [
    ["POST", `/imports/${last!.id}/undo`],
    ["POST", "/imports/reading", reading],
    ["PUT", "/region", { country: "US", currency: "USD", zone: "America/New_York", numbers: "point", tax: null }],
    ["PUT", "/rates", { currency: "COP", date: "2027-03-12", rate: "0.00025" }],
  ]);
  await Promise.all([a, b].map((d) => d.close()));
});

test("starting over reaches the other device, and both go on", async ({ browser }) => {
  const [a, b] = await two(browser);
  await inTurns(a, b, [
    ["POST", "/accounts", { ...account, id: bank }],
    ["POST", "/transactions", { ...tx, id: idOf("store"), amount: 5000, date: "2027-03-01", description: "Store" }],
    ["POST", "/start-over"],
    ["POST", "/accounts", { ...account, id: card, name: "New Bank" }],
  ]);
  expect((await a.read<{ name: string }[]>("/accounts")).map((c) => c.name)).toEqual(["New Bank"]);
  await Promise.all([a, b].map((d) => d.close()));
});
