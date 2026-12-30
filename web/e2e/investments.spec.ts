import { expect, test, type Page } from "@playwright/test";
import { addDays, monthOffset, today } from "../src/shared/lib/dates.ts";
import { balance, createAccount, createCdt, createStock, put, unique } from "./data.ts";

const money = (text: string) => new RegExp(`\\$\\s${text.replaceAll(".", "\\.")}(?!\\d|[.,]\\d)`);
const dialog = (page: Page) => page.getByRole("dialog");
/** The same day some years away. */
const years = (n: number) => `${Number(today().slice(0, 4)) + n}${today().slice(4).replace("02-29", "02-28")}`;
const total = (page: Page) => page.locator(".grand-total");

test("opens a CDT from the bank, sees it grow and receives it once", async ({ page }) => {
  const m = unique();
  await createAccount(page.request, `Bank ${m}`, 5_000_000);
  await page.goto("/inversiones");
  await page.getByRole("button", { name: "Agregar CDT" }).click();
  await dialog(page).getByRole("button", { name: "Guardar CDT" }).click();
  await expect(dialog(page).getByText("Escribe el capital.")).toBeVisible();
  await dialog(page).getByLabel("Nombre").fill(`CDT ${m}`);
  if (await dialog(page).getByLabel("Cuenta de inversión", { exact: true }).isVisible()) {
    await dialog(page).getByLabel("Cuenta de inversión", { exact: true }).selectOption({ label: "Otra…" });
  }
  await dialog(page).getByLabel("Banco o plataforma").fill(`CDT North ${m}`);
  await dialog(page).getByLabel("Capital").fill("1000000");
  await dialog(page).getByLabel("Tasa E.A. (%)").fill("10");
  await dialog(page).getByLabel("Abierto el").fill(years(-1));
  await dialog(page).getByLabel("Vence el").fill(today());
  await dialog(page).getByLabel("El dinero salió de").selectOption({ label: `Bank ${m}` });
  await dialog(page).getByText("Más detalles").click();
  await dialog(page).getByLabel("Año de").selectOption("360");
  await dialog(page).getByRole("button", { name: "Guardar CDT" }).click();
  await expect(page.getByRole("heading", { name: `CDT ${m}`, exact: true })).toBeVisible();
  // 10 % of a million, minus the 4 % withheld.
  await expect(total(page)).toHaveText(money("1.096.000"));
  expect(await balance(page, `Bank ${m}`)).toBe(4_000_000);

  await page.getByRole("button", { name: "Lo recibí" }).click();
  await expect(dialog(page).getByLabel("Recibiste, con el capital")).toHaveValue("1.096.000");
  await dialog(page).getByLabel("Recibiste, con el capital").fill("1095990");
  await dialog(page).getByLabel("El dinero llegó a").selectOption({ label: `Bank ${m}` });
  // The answer is lost on the way: repeating it does not receive it twice.
  await page.route("**/closing", async (r) => {
    await r.fetch();
    await r.abort();
  }, { times: 1 });
  await dialog(page).getByRole("button", { name: "Registrar", exact: true }).click();
  await expect(page.getByText(/^Recibido el/)).toContainText(money("95.990"));
  expect(await balance(page, `Bank ${m}`)).toBe(5_095_990);
  await page.reload();
  await page.getByRole("button", { name: "Deshacer el cierre" }).click();
  await expect(page.getByRole("button", { name: "Lo recibí" })).toBeVisible();
  expect(await balance(page, `Bank ${m}`)).toBe(4_000_000);
});

test("records the monthly interest and renews at the end", async ({ page }) => {
  const m = unique();
  await createAccount(page.request, `Savings ${m}`, 0);
  const opened = monthOffset(today(), -3);
  const id = await createCdt(page.request, `CDT South ${m}`, `Monthly ${m}`, 1_000_000, opened, monthOffset(today(), -1), "monthly");
  await page.goto(`/cdt?id=${id}`);
  await expect(page.getByRole("button", { name: "Lo renové" })).toBeDisabled();
  await page.getByRole("button", { name: /^Registrar intereses del/ }).click();
  await dialog(page).getByLabel("El dinero llegó a").selectOption({ label: `Savings ${m}` });
  await dialog(page).getByRole("button", { name: "Registrar", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Intereses recibidos" })).toBeVisible();
  expect(await balance(page, `Savings ${m}`)).toBe(7_974.14);
  await page.getByRole("button", { name: "Lo renové" }).click();
  await dialog(page).getByLabel("Capital del nuevo").fill("1000000");
  await dialog(page).getByRole("button", { name: "Renovar", exact: true }).click();
  await expect(page.getByRole("link", { name: "Viene de un CDT anterior" })).toBeVisible();
  await page.goto(`/cdt?id=${id}`);
  await expect(page.getByRole("link", { name: "Se renovó en otro CDT" })).toBeVisible();
});

test("follows a fund with its public price", { tag: "@server" }, async ({ page }) => {
  const m = unique();
  await page.goto("/inversiones");
  await page.getByRole("button", { name: "Buscar fondo" }).click();
  await dialog(page).getByLabel("Buscar el fondo").fill("south metals");
  await dialog(page).getByText(/Participación 401/).click();
  await expect(dialog(page).getByLabel("Nombre")).toHaveValue("SOUTHERN METALS");
  await dialog(page).getByLabel("Nombre").fill(`Gold ${m}`);
  const place = dialog(page).getByLabel("Cuenta de inversión", { exact: true });
  if (await place.isVisible()) await place.selectOption({ label: "Otra…" });
  await dialog(page).getByLabel("Banco o plataforma").fill(`Broker ${m}`);
  await dialog(page).getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(page.getByRole("heading", { name: `Gold ${m}`, exact: true })).toBeVisible();

  await page.getByRole("button", { name: "Aporte" }).click();
  await dialog(page).getByLabel("Fecha").fill(addDays(today(), -31));
  await dialog(page).getByLabel(/^Monto en/).fill("500000");
  // The units come from the price of that day.
  await expect(dialog(page).getByText(/Si lo dejas vacío, 100:/)).toBeVisible();
  await dialog(page).getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(total(page)).toHaveText(money("700.000"));
  await expect(page.getByText(/^100 unidades a \$\s7\.000, publicado/)).toBeVisible();
  await expect(page.getByText(money("200.000")).first()).toBeVisible();

  await page.getByRole("button", { name: "Retiro" }).click();
  await dialog(page).getByLabel(/^Monto en/).fill("7000000");
  await dialog(page).getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(dialog(page).getByRole("alert")).toContainText("No alcanzan las unidades");
  await dialog(page).getByLabel(/^Monto en/).fill("70000");
  await dialog(page).getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(page.getByText(/^90 unidades/)).toBeVisible();
  await page.getByRole("dialog", { name: "Retiro: guardado" }).getByRole("button", { name: "Deshacer" }).click();
  await expect(page.getByText(/^100 unidades/)).toBeVisible();
});

test("a typed price changes what a stock is worth, but not the income of the month", async ({ page }) => {
  const m = unique();
  const id = await createStock(page.request, `Exchange ${m}`, `Cement ${m}`, "10", 400_000);
  const month = async () => (await (await page.request.get("/api/summary")).json()).currencies;
  const before = await month();
  await page.goto(`/activo?id=${id}`);
  await page.getByRole("button", { name: "Escribir precio" }).click();
  await dialog(page).getByLabel(/^Valor de la unidad/).fill("45000,5");
  await dialog(page).getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(total(page)).toHaveText(money("450.005"));
  expect(await month()).toEqual(before);
  // The price is public; the units next to it would tell the amount.
  await page.evaluate(() => localStorage.setItem("keel-amounts", "hidden"));
  await page.reload();
  await expect(page.getByText(/^Unidades ocultas a/)).toBeVisible();
  await expect(page.locator("main")).not.toContainText(/10 unidades/);
  await page.evaluate(() => localStorage.removeItem("keel-amounts"));
  await page.reload();
  await page.getByRole("button", { name: /^Quitar el precio/ }).click();
  await expect(total(page)).toHaveText(money("400.000"));

  // The cash is negative until the contribution is recorded or corrected.
  await page.getByRole("link", { name: `Exchange ${m}` }).click();
  await expect(page.getByText(/Está en negativo/)).toBeVisible();
  await page.getByRole("button", { name: "Corregir el efectivo" }).click();
  await dialog(page).getByLabel("Efectivo que muestra la plataforma").fill("25000");
  await dialog(page).getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(total(page)).toHaveText(money("425.000"));
});

test("suggests the official dollar and lets another one be typed", { tag: "@server" }, async ({ page }) => {
  const m = unique();
  await createAccount(page.request, `Local ${m}`, 1_000_000);
  await createAccount(page.request, `Dólares ${m}`, 0, "USD");
  // The source is asked in the background as soon as there is a foreign account.
  await expect.poll(async () => (await (await page.request.get("/api/rates")).json()).length).toBeGreaterThan(0);
  // Another test may leave euros, and without their rate there is no total in pesos.
  await put(page.request, "/rates", { currency: "EUR", date: today(), rate: "4500" });
  await page.goto("/");
  await expect(page.getByText("Todo en pesos")).toBeVisible();
  await page.getByRole("button", { name: /^Registrar/ }).click();
  await dialog(page).getByText("Transferencia", { exact: true }).click();
  await dialog(page).getByLabel("Desde").selectOption({ label: `Local ${m}` });
  await dialog(page).getByLabel("Hacia").selectOption({ label: `Dólares ${m}` });
  await dialog(page).getByLabel("Sale en pesos").fill("400050");
  await dialog(page).getByRole("button", { name: /^Usar la tasa del/ }).click();
  await expect(dialog(page).getByLabel("Llega en dólares")).toHaveValue("100");
  await dialog(page).getByLabel("Llega en dólares").fill("98,5");
  await dialog(page).getByRole("button", { name: "Guardar transferencia" }).click();
  await expect(page.getByText("Transferencia guardada")).toBeVisible();
  expect(await balance(page, `Dólares ${m}`)).toBe(98.5);
});

test("a CDT about to end is announced on the dashboard and the calendar", async ({ page }) => {
  const m = unique();
  const id = await createCdt(page.request, `CDT East ${m}`, `Ending ${m}`, 2_000_000, years(-1), addDays(today(), 3));
  await page.goto("/");
  await page.getByRole("region", { name: "Debo pagar pronto" }).getByRole("link", { name: `Ending ${m}` }).click();
  await expect(page).toHaveURL(new RegExp(id));
  await page.getByRole("button", { name: "Eliminar", exact: true }).click();
  await page.getByRole("button", { name: `Sí, eliminar Ending ${m}` }).click();
  await expect(page.getByRole("heading", { name: `CDT East ${m}` })).toBeVisible();
  await expect(page.getByRole("link", { name: `Ending ${m}` })).toBeHidden();
});

test("an investment platform is born the same way from the accounts, and leads to what it holds", { tag: "@server" }, async ({ page }) => {
  const m = unique();
  await page.goto("/cuentas");
  await page.getByRole("button", { name: "Agregar cuenta" }).click();
  // The notice of what was saved is a dialog too.
  const form = page.locator(".sheet[role=dialog]");
  await form.getByLabel("Nombre").fill(`Platform ${m}`);
  await form.getByLabel("Tipo").selectOption("investment");
  await form.getByRole("button", { name: "Guardar cuenta" }).click();
  await expect(page.getByRole("heading", { name: `Platform ${m}`, exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Agregar acción" }).click();
  await expect(form.getByLabel("Acción", { exact: true })).toBeChecked();
  await expect(form.getByLabel("Cuenta de inversión", { exact: true }).locator("option:checked")).toHaveText(`Platform ${m}`);
  await page.keyboard.press("Escape");
  await expect(form).toBeHidden();
  await page.getByRole("button", { name: "Buscar fondo" }).click();
  await expect(form.getByLabel("Buscar el fondo")).toBeVisible();
});
