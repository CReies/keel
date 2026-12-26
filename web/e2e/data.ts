import { expect, type APIRequestContext, type Page, type PlaywrightWorkerArgs } from "@playwright/test";
import { today, addDays } from "../src/shared/lib/dates.ts";
import { newId } from "../src/shared/lib/id.ts";

export const PASSWORD = "a made-up password";

/** Tells apart the data of each test. */
export const unique = () => Math.random().toString(36).slice(2, 8);

/** Someone else in the same Keel, already with a password. Their requests go as those of the app. */
export async function addPerson(admin: APIRequestContext, playwright: PlaywrightWorkerArgs["playwright"], baseURL: string, name = `person-${unique()}`) {
  const { user, code } = await post<{ user: { id: string }; code: string }>(admin, "/users", { name });
  const api = await playwright.request.newContext({ baseURL });
  await post(api, "/setup", { code, password: PASSWORD, device: "Phone" });
  return { id: user.id, name, api };
}

export async function balance(page: Page, account: string): Promise<number> {
  const accounts: { name: string; balance: number }[] = await (await page.request.get("/api/accounts")).json();
  return accounts.find((c) => c.name === account)!.balance / 100;
}

export async function post<T = unknown>(api: APIRequestContext, path: string, data: unknown): Promise<T> {
  const r = await api.post(`/api${path}`, { data });
  expect(r.ok(), await r.text()).toBe(true);
  return r.json();
}

export async function createAccount(api: APIRequestContext, name: string, balance: number, currency = "COP", charges_gmf = false, kind = "bank") {
  const id = newId();
  await post(api, "/accounts", {
    id, name, currency, charges_gmf, kind, opening_balance: balance * 100, opening_date: addDays(today(), -70),
  });
  return id;
}

export const createExpense = (api: APIRequestContext, account_id: string, amount: number, description: string, extra: object = {}) =>
  post(api, "/transactions", {
    id: newId(), date: today(), kind: "expense", account_id, to_account_id: null, amount: amount * 100, to_amount: null,
    category_id: null, description, note: "", tags: [], charges_gmf: false, ...extra,
  });

/** A card whose last cutoff was yesterday: 600,000 in 2 installments with the first one paid, 850,000 in 1 and 1,200,000 in 3. */
export async function createCard(api: APIRequestContext, name: string, limit: number, { interest = false } = {}) {
  const id = await createAccount(api, name, 0, "COP", false, "card");
  const bank = await createAccount(api, `Payments ${name}`, 5_000_000);
  const cutoff = addDays(today(), -1);
  await configureCard(api, id, limit, { rate: interest ? "25" : null });
  const buy = (amount: number, days: number, installments: number, description: string, with_interest = false) =>
    createExpense(api, id, amount, description, {
      date: addDays(cutoff, -days),
      card: { nature: "purchase", installments, with_interest, annual_rate: null, target_id: null },
    });
  await buy(600_000, 40, 2, "Chair", interest);
  await createExpense(api, bank, interest ? 311_262 : 300_000, "Pago", { kind: "transfer", to_account_id: id, date: addDays(cutoff, -25) });
  await buy(850_000, 3, 1, "Tickets");
  await buy(1_200_000, 1, 3, "Fridge");
  return id;
}

export async function configureCard(api: APIRequestContext, id: string, limit: number, { rate = null as string | null } = {}) {
  const r = await api.put(`/api/cards/${id}`, {
    data: {
      version: 0, credit_limit: limit * 100, last4: "4821",
      terms: {
        cutoff_day: Number(addDays(today(), -1).slice(8)), includes_cutoff_day: true, payment: { rule: "days_after", value: 20 }, monthly_fee: 0,
        interest_method: "monthly", defers_first_interest: false, charges_payment_day: false, excess: "last_installments",
        truncates_installments: false, alternative_percent: null,
      },
      rates: { purchase: rate ? [{ from: "2020-01-01", annual: rate }] : [], advance: [], late: [] },
    },
  });
  expect(r.ok(), await r.text()).toBe(true);
}

/** Monthly from today and asking first, unless told otherwise. */
export async function createSchedule(
  api: APIRequestContext, account_id: string, name: string, amount: number,
  { start = today(), automatic = false, subscription = false, kind = "expense" } = {},
) {
  const id = newId();
  await post(api, "/schedules", {
    id, name, kind, amount: Math.round(amount * 100), account_id, to_account_id: null, category_id: null, charges_gmf: false, subscription, automatic,
    recurrence: { start, unit: "month", every: 1, month_end: false, until: null },
  });
  return id;
}

/** A CDT at 10 % a year, without a withholding: a whole year of 360 days earns exactly that. */
export async function createCdt(api: APIRequestContext, place: string, name: string, principal: number, opened: string, maturity: string, payout = "maturity") {
  const id = newId();
  await post(api, "/cdts", {
    id, place: { account_id: newId(), name: place }, name, funding: null,
    terms: { principal: Math.round(principal * 100), annual: "10", opened, maturity, day_count: "360", payout, withholding: "0" },
  });
  return id;
}

/** Bought a month ago. */
export async function createStock(api: APIRequestContext, place: string, name: string, units: string, amount: number, currency = "COP") {
  const id = newId();
  await post(api, "/assets", { id, place: { account_id: newId(), name: place, currency }, name, kind: "stock", fund_code: null });
  const r = await api.put(`/api/assets/${id}/operations`, {
    data: { id: newId(), version: 0, date: addDays(today(), -30), kind: "buy", units, amount: Math.round(amount * 100), fee: 0, fx: null },
  });
  if (!r.ok()) throw new Error(await r.text());
  return id;
}

export async function put<T = unknown>(api: APIRequestContext, path: string, data: unknown): Promise<T> {
  const r = await api.put(`/api${path}`, { data });
  expect(r.ok(), await r.text()).toBe(true);
  return r.json();
}

/** With part of an account, as an amount or as a percentage. */
export async function createGoal(api: APIRequestContext, name: string, target: number, shares: Record<string, number | string> = {}, deadline: string | null = null) {
  const id = newId();
  await post(api, "/goals", { id, name, currency: "COP", kind: "saving", target: Math.round(target * 100), months: null, deadline });
  await put(api, `/goals/${id}/shares`, {
    version: 1,
    shares: Object.entries(shares).map(([account_id, s]) => ({ account_id, share: typeof s === "number" ? { by: "amount", amount: Math.round(s * 100) } : { by: "percent", percent: s } })),
  });
  return id;
}

export const setBudget = (api: APIRequestContext, category_id: string, amount: number | null, currency = "COP") =>
  put(api, "/budgets", { category_id, currency, from: today(), amount: amount && Math.round(amount * 100) });

/** From before what Keel knows, unless an account is given. */
export async function createLoan(api: APIRequestContext, name: string, direction: "lent" | "borrowed", amount: number, { account = "", due = null as string | null, annual = null as string | null, installment = null as number | null } = {}) {
  const id = newId();
  await post(api, "/loans", {
    id, name, direction, currency: "COP", amount: Math.round(amount * 100), date: addDays(today(), -30), annual, due, installment: installment && installment * 100,
    money: account ? { source: "new", transaction_id: newId(), account_id: account, charges_gmf: false } : null,
  });
  return id;
}

export const payLoan = (api: APIRequestContext, loan: string, account_id: string, amount: number, interest = 0) =>
  post(api, `/loans/${loan}/payments`, {
    money: { source: "new", transaction_id: newId(), account_id, charges_gmf: false }, amount: Math.round(amount * 100), date: today(), interest: Math.round(interest * 100), interest_id: newId(),
  });

/** Made-up data with enough volume to review the screens. */
export async function seed(api: APIRequestContext) {
  const north = await createAccount(api, "North Bank", 6_200_000, "COP", true);
  const south = await createAccount(api, "South Wallet", 380_000);
  await createAccount(api, "Cash box", 145_000);
  await createAccount(api, "Dólares", 320, "USD");
  const list: [number, string, number, string, string][] = [
    [0, "Lunch", 24_500, "comida", south], [1, "Weekly groceries", 412_300, "mercado", north], [2, "Taxi", 18_900, "transporte", south],
    [3, "Power", 186_420, "servicios", north], [5, "Cinema", 52_000, "entretenimiento", south], [6, "Pet food", 138_000, "mascotas", north],
    [8, "Online course", 95_000, "educacion", north], [9, "Pharmacy", 41_750, "salud", south], [12, "Music", 17_900, "suscripciones-y-celular", north],
    [14, "Café", 9_800, "comida", south], [18, "Headphones", 249_900, "compras", north], [33, "Weekly groceries", 388_100, "mercado", north],
    [35, "Dinner", 86_000, "comida", south], [40, "Shoes", 310_000, "compras", north],
  ];
  for (const [days, text, amount, category, account] of list) {
    await createExpense(api, account, amount, text, { date: addDays(today(), -days), category_id: category, tags: days === 18 ? ["gift"] : [] });
  }
  await createExpense(api, north, 4_300_000, "Payroll", { kind: "income", category_id: "ingresos", date: addDays(today(), -8) });
  await createExpense(api, north, 500_000, "", { kind: "transfer", to_account_id: south, charges_gmf: true, date: addDays(today(), -4) });
}
