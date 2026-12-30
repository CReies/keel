import { expect, test, type Page } from "@playwright/test";
import type { Calendar } from "../src/api/types/schedules/Calendar";
import { addDays, dayAndMonth, monthOffset, shortDate, today } from "../src/shared/lib/dates.ts";
import { balance, createAccount, createCard, createExpense, createSchedule, post, unique } from "./data.ts";

const money = (text: string) => new RegExp(`\\$\\s${text.replaceAll(".", "\\.")}(?![\\d.,])`);
const dialog = (page: Page) => page.getByRole("dialog");
const history = (page: Page) => page.getByRole("region", { name: "Historial" });

async function count(page: Page, text: string): Promise<number> {
  const r = await (await page.request.get(`/api/transactions?text=${text}`)).json();
  return r.transactions.length;
}

test("schedules a subscription that records itself only once", async ({ page }) => {
  const m = unique();
  await createAccount(page.request, `Bank ${m}`, 500_000);
  await page.goto("/programados");
  await page.getByRole("button", { name: "Programar", exact: true }).click();
  await dialog(page).getByRole("button", { name: "Programar", exact: true }).click();
  await expect(dialog(page).getByText("Escribe un nombre.")).toBeVisible();
  await expect(dialog(page).getByText("Escribe el monto.")).toBeVisible();
  await dialog(page).getByLabel("Nombre").fill(`Music ${m}`);
  await dialog(page).getByLabel(/^Monto en/).fill("17900");
  await dialog(page).getByLabel("Cuenta", { exact: true }).selectOption({ label: `Bank ${m}` });
  await dialog(page).getByText("Registrarlo solo").click();
  await dialog(page).getByLabel("Es una suscripción").check();
  await dialog(page).getByRole("button", { name: "Programar", exact: true }).click();
  await expect(page.getByRole("heading", { name: `Music ${m}`, exact: true })).toBeVisible();
  await expect(history(page)).toContainText("Registrado");
  await page.reload();
  await expect(history(page).getByRole("listitem")).toHaveCount(1);
  expect(await balance(page, `Bank ${m}`)).toBe(482_100);
  expect(await count(page, m)).toBe(1);
});

test("if the answer is lost, confirming again does not duplicate", { tag: "@server" }, async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Light ${m}`, 500_000);
  const id = await createSchedule(page.request, account, `Power ${m}`, 180_000);
  await page.goto(`/programado?id=${id}`);
  await page.getByRole("button", { name: /^Confirmar Power/ }).click();
  await dialog(page).getByLabel("Monto").fill("191500");
  await expect(dialog(page).getByText(/Son \$\s11\.500 más que lo previsto/)).toBeVisible();
  // It is a bill and not a subscription: the price stays unless asked.
  await expect(dialog(page).getByLabel("Usar este monto de ahora en adelante")).not.toBeChecked();
  const save = dialog(page).getByRole("button", { name: "Registrar", exact: true });
  await page.route("**/occurrences/*", (r) => r.abort(), { times: 1 });
  await save.click();
  await expect(dialog(page).getByRole("alert")).toContainText("No hay conexión");
  // Now the server saves, but the answer never arrives: the page finds out by itself.
  await page.route("**/occurrences/*", async (r) => {
    await r.fetch();
    await r.abort();
  }, { times: 1 });
  await save.click();
  await expect(history(page)).toContainText(money("191.500"));
  await expect(dialog(page)).toBeHidden();
  const again = await page.request.put(`/api/schedules/${id}/occurrences/${today()}`, {
    data: { action: "record", date: today(), amount: 191_500_00, update_price: false },
  });
  expect(again.ok()).toBe(true);
  expect(await balance(page, `Light ${m}`)).toBe(308_500);
  expect(await count(page, m)).toBe(1);
});

test("an answer is undone, skipped and opened again", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Water ${m}`, 500_000);
  const id = await createSchedule(page.request, account, `Aqueduct ${m}`, 60_000);
  await page.goto(`/programado?id=${id}`);
  await page.getByRole("button", { name: /^Confirmar/ }).click();
  await dialog(page).getByRole("button", { name: "Registrar", exact: true }).click();
  await expect(page.getByText(`Aqueduct ${m} registrado`)).toBeVisible();
  expect(await balance(page, `Water ${m}`)).toBe(440_000);
  await page.getByRole("button", { name: "Deshacer" }).click();
  await expect(page.getByRole("button", { name: /^Confirmar/ })).toBeVisible();
  expect(await balance(page, `Water ${m}`)).toBe(500_000);
  await page.getByRole("button", { name: /^Omitir Aqueduct/ }).click();
  await expect(history(page)).toContainText("Omitido");
  await history(page).getByRole("button", { name: /^Volver a abrir/ }).click();
  await expect(page.getByRole("button", { name: /^Confirmar/ })).toBeVisible();
});

test("a higher price is announced and leaves the history alone", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Screen ${m}`, 500_000);
  const id = await createSchedule(page.request, account, `Series ${m}`, 38_900, { automatic: true, subscription: true });
  await page.goto(`/programado?id=${id}`);
  await page.getByRole("button", { name: "Cambiar monto" }).click();
  await dialog(page).getByLabel(/^Nuevo monto/).fill("44900");
  await dialog(page).getByRole("button", { name: "Cambiar monto" }).click();
  await expect(page.getByText(/sube de \$\s38\.900 a \$\s44\.900 desde el .*un 15\s% más/)).toBeVisible();
  await expect(history(page)).toContainText(money("38.900"));
  expect(await balance(page, `Screen ${m}`)).toBe(461_100);
  await page.goto("/");
  await expect(page.getByRole("region", { name: "Debo pagar pronto" })).toContainText(`Series ${m} sube`);
  await page.goto("/programados");
  await expect(page.getByRole("region", { name: /al mes/i }).first()).toContainText("al año");
  await expect(page.getByRole("listitem").filter({ hasText: `Series ${m}` })).toContainText(money("44.900"));
});

test("pauses, resumes and cancels without touching what was recorded", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Gym ${m}`, 500_000);
  // With none going on, the list of the canceled ones would already be open.
  await createSchedule(page.request, account, `Other ${m}`, 10_000, { start: addDays(today(), 5) });
  const id = await createSchedule(page.request, account, `Fee ${m}`, 90_000, { automatic: true });
  await page.goto(`/programado?id=${id}`);
  await page.getByRole("button", { name: "Pausar" }).click();
  await expect(page.getByRole("heading", { name: "En pausa", exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Reanudar" }).click();
  await expect(page.getByRole("button", { name: /^Registrar ya/ })).toBeVisible();
  await page.getByRole("button", { name: "Cancelar programado" }).click();
  await expect(page.getByRole("heading", { name: "Cancelado", exact: true })).toBeVisible();
  await expect(history(page).getByRole("listitem")).toHaveCount(1);
  expect(await balance(page, `Gym ${m}`)).toBe(410_000);
  await expect(page.getByRole("button", { name: "Eliminar" })).toBeHidden();
  await page.goto("/programados");
  await page.getByText(/^En pausa, cancelados y terminados/).click();
  await expect(page.getByRole("listitem").filter({ hasText: `Fee ${m}` })).toContainText("Cancelado");
});

test("the 31st reaches February and survives an edit", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Rent ${m}`, 0);
  const year = Number(today().slice(0, 4)) + 1;
  const id = await createSchedule(page.request, account, `House ${m}`, 1_200_000, { start: `${year}-01-31` });
  const datesOf = async (month: string) => {
    const c: Calendar = await (await page.request.get(`/api/calendar?from=${month}&to=${addDays(monthOffset(month, 1), -1)}`)).json();
    return c.items.filter((i) => i.id === id).map((i) => i.date);
  };
  const february = addDays(`${year}-03-01`, -1);
  expect(await datesOf(`${year}-02-01`)).toEqual([february]);
  await page.goto(`/programado?id=${id}`);
  await expect(page.getByText(/Cada mes, el último día/)).toBeVisible();
  await page.getByRole("button", { name: "Editar" }).click();
  await dialog(page).getByLabel("Nombre").fill(`Apartment ${m}`);
  await dialog(page).getByRole("button", { name: "Guardar cambios" }).click();
  await expect(page.getByRole("heading", { name: `Apartment ${m}` })).toBeVisible();
  expect(await datesOf(`${year}-02-01`)).toEqual([february]);
  expect(await datesOf(`${year}-03-01`)).toEqual([`${year}-03-31`]);
});

test("the dashboard and the calendar join schedules and cards", async ({ page }) => {
  const m = unique();
  const card = await createCard(page.request, `Visa ${m}`, 8_000_000);
  const soon = addDays(today(), 3);
  await createSchedule(page.request, card, `Cloud ${m}`, 12_000, { start: soon, subscription: true });
  const bank = await createAccount(page.request, `Box ${m}`, 100_000);
  await createSchedule(page.request, bank, `Water ${m}`, 70_000);
  await page.goto("/");
  const section = page.getByRole("region", { name: "Debo pagar pronto" });
  await expect(section.getByRole("listitem").filter({ hasText: `Cloud ${m}` })).toContainText(`Se carga a Visa ${m}`);
  await expect(section.getByRole("listitem").filter({ hasText: `Water ${m}` })).toContainText("Por confirmar");
  await section.getByRole("button", { name: new RegExp(`Confirmar Water ${m}`) }).click();
  await dialog(page).getByRole("button", { name: "Registrar", exact: true }).click();
  // While the sheet is open, the dashboard behind it already counts as hidden.
  await expect(page.getByText(`Water ${m} registrado`).first()).toBeVisible();
  await expect(section).toBeVisible();
  await expect(section.getByText(`Water ${m}`)).toBeHidden();
  expect(await balance(page, `Box ${m}`)).toBe(30_000);

  // The payment of the card is due 20 days after yesterday's cutoff.
  const due = addDays(today(), 19);
  await page.goto("/calendario");
  if (due.slice(0, 7) !== today().slice(0, 7)) await page.getByRole("button", { name: "Mes siguiente" }).click();
  await page.getByRole("button", { name: new RegExp(`^${dayAndMonth(due)}(:|$)`) }).click();
  const item = page.getByRole("listitem").filter({ hasText: `Visa ${m}` }).filter({ hasText: money("1.550.000") });
  await expect(item).toContainText("Pago mínimo");
  await item.getByRole("link").click();
  await expect(page.getByRole("region", { name: "Último corte" })).toContainText(shortDate(due));
});

test("recognizes what already existed and what the bank charged", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Mixed ${m}`, 500_000);
  await createExpense(page.request, account, 25_000, `Daily ${m}`);
  const id = await createSchedule(page.request, account, `Daily ${m}`, 25_000, { automatic: true });
  await page.goto(`/programado?id=${id}`);
  await expect(page.getByText("No se registró solo: hay un movimiento parecido.")).toBeVisible();
  await page.getByRole("button", { name: /^Confirmar/ }).click();
  await dialog(page).getByRole("button", { name: "Es ese mismo" }).click();
  await expect(history(page)).toContainText("Enlazado a un movimiento");
  expect(await balance(page, `Mixed ${m}`)).toBe(475_000);

  const series = await createSchedule(page.request, account, `Cable${m}`, 60_000, { automatic: true, subscription: true });
  await post(page.request, "/imports/reading", {
    file: "statement.pdf",
    readings: [{ account_id: account, product: null, cutoffs: [], rows: [{ date: today(), description: `CABLE${m}*CITY`, amount: -66_000_00 }] }],
  });
  await page.goto(`/programado?id=${series}`);
  await expect(page.getByText(/El banco cobró/)).toContainText(money("66.000"));
  await page.getByRole("button", { name: "Dejar solo el del banco" }).click();
  await expect(page.getByText(/El banco cobró/)).toBeHidden();
  await expect(history(page)).toContainText(money("66.000"));
  expect(await balance(page, `Mixed ${m}`)).toBe(409_000);
});

test("deleting asks once more, like everything that cannot be undone", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 1_000_000);
  const id = await createSchedule(page.request, bank, `Gym ${m}`, 90_000, { start: addDays(today(), 5) });
  const exists = async () => (await page.request.get(`/api/schedules/${id}`)).ok();
  await page.goto(`/programado?id=${id}`);
  await page.getByRole("button", { name: "Eliminar", exact: true }).click();
  await page.getByRole("button", { name: "No", exact: true }).click();
  await page.getByRole("button", { name: "Eliminar", exact: true }).click();
  await expect(page.getByRole("button", { name: `Sí, eliminar Gym ${m}` })).toBeVisible();
  expect(await exists()).toBe(true);
  await page.getByRole("button", { name: `Sí, eliminar Gym ${m}` }).click();
  await expect(page.getByText(`Gym ${m} eliminado`)).toBeVisible();
  await expect(page.getByRole("heading", { name: "Programados" })).toBeVisible();
  expect(await exists()).toBe(false);
});
