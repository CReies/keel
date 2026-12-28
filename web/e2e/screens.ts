import { request, type Page } from "@playwright/test";
import { addDays, monthOffset, today } from "../src/shared/lib/dates.ts";
import { createAccount, createCard, createCdt, createGoal, createLoan, createSchedule, createStock, PASSWORD, payLoan, post, put, seed, setBudget } from "./data.ts";

/** What `compare.ts` goes through. */
export type Screen = { name: string; path: string; prepare?: (page: Page) => Promise<unknown>; act?: (page: Page) => Promise<unknown> };

/** Something of everything there is in Keel. */
export async function fill(url: string, code: string) {
  const api = await request.newContext({ baseURL: url });
  await post(api, "/setup", { code, password: PASSWORD, device: "Compare" });
  await seed(api);
  const main = await post<{ id: string }>(api, "/categories", { name: "Juegos de mesa", kind: "expense", parent_id: null });
  await post(api, "/categories", { name: "Fichas y tableros con un nombre muy largo", kind: "expense", parent_id: main.id });
  const old = await post<{ id: string; name: string }>(api, "/categories", { name: "Sellos", kind: "expense", parent_id: null });
  await put(api, `/categories/${old.id}`, { name: old.name, archived: true, place: { parent_id: null } });
  const card = await createCard(api, "Visa", 8_000_000, { interest: true });
  const account = await createAccount(api, "Fixed costs", 3_000_000);
  const schedule = await createSchedule(api, account, "Series", 38_900, { subscription: true });
  await createSchedule(api, account, "Insurance", 210_000, { start: addDays(today(), 6) });
  const cdt = await createCdt(api, "East Bank", "CDT 6 meses", 3_000_000, addDays(today(), -100), addDays(today(), 80), "monthly");
  const asset = await createStock(api, "Broker", "Valley Power", "120", 1_380_000);
  const goal = await createGoal(api, "Trip", 3_600_000, { [account]: "25" }, monthOffset(today(), 7));
  for (const [category, amount] of [["cotidianos", 900_000], ["mercado", 300_000], ["salud", 120_000]] as const) await setBudget(api, category, amount);
  const loan = await createLoan(api, "Credit", "borrowed", 1_500_000, { account, annual: "21,5", due: addDays(today(), 200) });
  await payLoan(api, loan, account, 280_000, 25_000);
  await createLoan(api, "Alice", "lent", 350_000, { due: addDays(today(), -2) });
  const lent = await createLoan(api, "Bob", "lent", 200_000);
  const done = await createGoal(api, "Bicycle", 900_000);
  await put(api, `/goals/${done}/closing`, { date: today(), purchase: null });
  const paused = await createSchedule(api, account, "Club", 80_000, { subscription: true, start: addDays(today(), 9) });
  await put(api, `/schedules/${paused}/status`, { version: 1, status: "paused" });
  await createSchedule(api, account, "Salary", 5_200_000, { kind: "income", start: addDays(today(), 4) });
  await createSchedule(api, card, "Cloud", 12_900, { subscription: true, start: addDays(today(), 3) });
  const matured = await createCdt(api, "West Bank", "CDT 3 meses", 2_000_000, addDays(today(), -95), addDays(today(), -5));
  const foreign = await createStock(api, "World Broker", "World Index", "10", 1_500, "USD");
  const { accounts } = await (await api.get("/api/investments")).json();
  const investment = accounts.find((a: { name: string }) => a.name === "Broker").id;
  const plain = await createCard(api, "Mastercard", 1_600_000);
  await put(api, `/cards/${plain}/statements/${addDays(today(), -1)}`, { due: addDays(today(), 19), minimum: 155_200_000, total: 235_200_000, interest: 200_000, late_interest: 0 });
  const bare = await createAccount(api, "Store Card", 0, "COP", false, "card");
  const session = await api.storageState();
  await api.dispose();
  return { session, ids: { card, account, schedule, cdt, asset, goal, done, loan, lent, paused, matured, foreign, investment, plain, bare } };
}

/** What this device keeps is painted at once: without it, what is seen is the wait. */
const forgetKept = (page: Page) =>
  page.evaluate(async () => {
    const done = <T>(r: IDBRequest<T>) => new Promise<T>((yes, no) => { r.onsuccess = () => yes(r.result); r.onerror = () => no(r.error); });
    for (const { name } of await indexedDB.databases()) {
      const db = await done(indexedDB.open(name!));
      if (db.objectStoreNames.contains("saved")) await done(db.transaction("saved", "readwrite").objectStore("saved").clear());
      db.close();
    }
  });

/** With `inside`, the one of the open sheet. */
const press = (name: string | RegExp, inside = false) => (page: Page) => (inside ? page.locator(".sheet") : page).getByRole("button", { name, exact: typeof name === "string" }).first().click();
const choose = (label: string, value: string) => (page: Page) => page.getByRole("dialog").getByLabel(label).selectOption(value);
/** What Keel would say to one that has just begun. */
const answer = (path: string, json: unknown) => (page: Page) => page.route(`**/api/${path}`, (r) => r.fulfill({ json }));
const inTurn = (...steps: ((page: Page) => Promise<unknown>)[]) => async (page: Page) => {
  for (const step of steps) await step(page);
};

export const screensOf = (ids: Record<"card" | "account" | "schedule" | "cdt" | "asset" | "goal" | "done" | "loan" | "lent" | "paused" | "matured" | "foreign" | "investment" | "plain" | "bare", string>): Screen[] => [
  { name: "categories", path: "/finanzas" },
  { name: "categories-new", path: "/finanzas", act: press("Agregar categoría") },
  { name: "categories-unnamed", path: "/finanzas", act: inTurn(press("Agregar categoría"), press("Guardar categoría")) },
  { name: "categories-edit", path: "/finanzas", act: press("Mercado") },
  { name: "categories-moved", path: "/finanzas", act: inTurn(press("Mercado"), (page) => page.getByLabel("Dentro de").selectOption({ index: 0 })) },
  { name: "categories-parent", path: "/finanzas", act: press("Juegos de mesa") },
  { name: "categories-archived", path: "/finanzas", act: press(/^Sellos/) },
  { name: "categories-loading", path: "/finanzas", prepare: async (page) => {
    await forgetKept(page);
    await page.route("**/api/categories", () => {});
  } },
  { name: "categories-failure", path: "/finanzas", prepare: (page) => page.route("**/api/categories", (r) => r.fulfill({ status: 500, json: { code: "internal" } })) },
  { name: "dashboard", path: "/" },
  { name: "transactions", path: "/movimientos" },
  { name: "record", path: "/", act: press(/^Registrar/) },
  { name: "accounts", path: "/cuentas" },
  { name: "account", path: `/cuenta?id=${ids.account}` },
  { name: "account-new", path: "/cuentas", act: press("Agregar cuenta") },
  { name: "cards", path: "/tarjetas" },
  { name: "card", path: `/tarjeta?id=${ids.card}` },
  { name: "cards-empty", path: "/tarjetas", prepare: answer("cards", []) },
  { name: "card-settings", path: `/tarjeta?id=${ids.card}`, act: press("Configurar") },
  { name: "card-settings-errors", path: `/tarjeta?id=${ids.bare}`, act: inTurn(press("Configurar tarjeta"), press("Agregar tasa de compras"), press("Guardar tarjeta")) },
  { name: "card-rules", path: `/tarjeta?id=${ids.card}`, act: inTurn(press("Configurar"), (page) => page.getByText("Reglas del banco").click()) },
  { name: "card-statement", path: `/tarjeta?id=${ids.card}`, act: press("Escribir los valores del extracto") },
  { name: "card-simulated", path: `/tarjeta?id=${ids.card}`, act: async (page) => {
    await page.getByLabel("Si pago").fill("1950000");
    await page.getByText("Cubre el mínimo.").waitFor();
  } },
  { name: "card-later", path: `/tarjeta?id=${ids.card}`, act: (page) => page.getByText(/^Los cortes siguientes/).click() },
  { name: "card-real", path: `/tarjeta?id=${ids.plain}`, act: (page) => page.getByText("Comparar con lo calculado").first().click() },
  { name: "card-bare", path: `/tarjeta?id=${ids.bare}` },
  { name: "card-missing", path: "/tarjeta?id=none" },
  { name: "schedules", path: "/programados" },
  { name: "schedules-new", path: "/programados", act: press("Programar") },
  { name: "schedule", path: `/programado?id=${ids.schedule}` },
  { name: "schedules-transfer", path: "/programados", act: inTurn(press("Programar"), (page) => page.getByText("Transferencia", { exact: true }).click()) },
  { name: "schedules-unnamed", path: "/programados", act: inTurn(press("Programar"), press(/^Programar$/, true)) },
  { name: "schedules-empty", path: "/programados", prepare: answer("schedules", { schedules: [], totals: [] }) },
  { name: "schedule-edit", path: `/programado?id=${ids.schedule}`, act: press("Editar") },
  { name: "schedule-price", path: `/programado?id=${ids.schedule}`, act: press("Cambiar monto") },
  { name: "schedule-confirm", path: `/programado?id=${ids.schedule}`, act: press(/^Confirmar/) },
  { name: "schedule-paused", path: `/programado?id=${ids.paused}` },
  { name: "schedule-missing", path: "/programado?id=none" },
  { name: "calendar", path: "/calendario" },
  { name: "calendar-next", path: "/calendario", act: press("Mes siguiente") },
  { name: "investments", path: "/inversiones" },
  { name: "cdt", path: `/cdt?id=${ids.cdt}` },
  { name: "cdt-new", path: "/inversiones", act: press("Agregar CDT") },
  { name: "investments-rate", path: "/inversiones", act: press("Escribir la del dólar") },
  { name: "investments-empty", path: "/inversiones", prepare: answer("investments", { accounts: [], totals: [], rates: [] }) },
  { name: "investment-account", path: `/inversiones?id=${ids.investment}` },
  { name: "investment-cash", path: `/inversiones?id=${ids.investment}`, act: press("Corregir el efectivo") },
  { name: "cdt-edit", path: `/cdt?id=${ids.cdt}`, act: press("Editar") },
  { name: "cdt-receipt", path: `/cdt?id=${ids.cdt}`, act: press(/^Registrar intereses del/) },
  { name: "cdt-matured", path: `/cdt?id=${ids.matured}` },
  { name: "cdt-renew", path: `/cdt?id=${ids.matured}`, act: press("Lo renové") },
  { name: "cdt-close", path: `/cdt?id=${ids.matured}`, act: press("Lo recibí") },
  { name: "cdt-delete", path: `/cdt?id=${ids.matured}`, act: press("Eliminar") },
  { name: "cdt-missing", path: "/cdt?id=none" },
  { name: "asset", path: `/activo?id=${ids.asset}` },
  { name: "asset-foreign", path: `/activo?id=${ids.foreign}` },
  { name: "asset-new", path: "/inversiones", act: press("Buscar fondo") },
  { name: "asset-new-errors", path: "/inversiones", act: inTurn(press("Buscar fondo"), press("Guardar", true)) },
  { name: "asset-edit", path: `/activo?id=${ids.asset}`, act: press("Editar") },
  { name: "asset-price", path: `/activo?id=${ids.asset}`, act: press("Escribir precio") },
  { name: "asset-buy", path: `/activo?id=${ids.foreign}`, act: press("Compra") },
  { name: "asset-operation", path: `/activo?id=${ids.asset}`, act: press(/^Compra, /) },
  { name: "goals", path: "/objetivos" },
  { name: "goals-new", path: "/objetivos", act: press("Agregar objetivo") },
  { name: "goal", path: `/objetivo?id=${ids.goal}` },
  { name: "goal-delete", path: `/objetivo?id=${ids.goal}`, act: press("Eliminar") },
  { name: "goals-emergency", path: "/objetivos", act: inTurn(press("Agregar objetivo"), (page) => page.getByText("Emergencias").click()) },
  { name: "goals-unnamed", path: "/objetivos", act: inTurn(press("Agregar objetivo"), press("Guardar objetivo")) },
  { name: "goals-empty", path: "/objetivos", prepare: answer("goals", { goals: [], closed: [], totals: [], accounts: [] }) },
  { name: "goal-edit", path: `/objetivo?id=${ids.goal}`, act: press("Editar") },
  { name: "goal-shares", path: `/objetivo?id=${ids.goal}`, act: press("Cambiar el reparto") },
  { name: "goal-close", path: `/objetivo?id=${ids.goal}`, act: press("Terminar") },
  { name: "goal-close-existing", path: `/objetivo?id=${ids.goal}`, act: inTurn(press("Terminar"), choose("¿Compraste algo con este ahorro?", "existing"), press("Terminar objetivo")) },
  { name: "goal-closed", path: `/objetivo?id=${ids.done}` },
  { name: "goal-missing", path: "/objetivo?id=none" },
  { name: "budgets", path: "/presupuestos" },
  { name: "budgets-new", path: "/presupuestos", act: press("Agregar presupuesto") },
  { name: "budgets-unnamed", path: "/presupuestos", act: inTurn(press("Agregar presupuesto"), press("Guardar presupuesto")) },
  { name: "budgets-edit", path: "/presupuestos", act: press(/^Editar el presupuesto/) },
  { name: "budgets-empty", path: "/presupuestos?mes=2024-01" },
  { name: "loans", path: "/prestamos" },
  { name: "loan", path: `/prestamo?id=${ids.loan}` },
  { name: "loan-payment", path: `/prestamo?id=${ids.loan}`, act: press("Registrar abono") },
  { name: "loans-new", path: "/prestamos", act: press("Agregar préstamo") },
  { name: "loans-unnamed", path: "/prestamos", act: inTurn(press("Agregar préstamo"), press("Guardar préstamo")) },
  { name: "loans-empty", path: "/prestamos", prepare: answer("loans", []) },
  { name: "loan-lent", path: `/prestamo?id=${ids.lent}` },
  { name: "loan-edit", path: `/prestamo?id=${ids.loan}`, act: press("Editar") },
  { name: "loan-payment-existing", path: `/prestamo?id=${ids.loan}`, act: inTurn(press("Registrar abono"), choose("Pagaste desde", "existing"), press("Registrar abono")) },
  { name: "loan-interest", path: `/prestamo?id=${ids.loan}`, act: press(/^Intereses del abono/) },
  { name: "loan-missing", path: "/prestamo?id=none" },
  { name: "banker", path: "/banker" },
  { name: "import", path: "/importar" },
  { name: "settings", path: "/ajustes" },
  { name: "my-account", path: "/mi-cuenta" },
  { name: "appearance", path: "/apariencia" },
  { name: "assistant", path: "/asistente" },
  { name: "data", path: "/datos" },
  { name: "plugins", path: "/plugins" },
  { name: "system", path: "/sistema" },
  { name: "users", path: "/usuarios" },
];
