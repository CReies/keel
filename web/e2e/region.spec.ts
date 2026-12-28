import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Browser, type PlaywrightWorkerArgs } from "@playwright/test";
import { addDays, today } from "../src/shared/lib/dates.ts";
import { addPerson, createAccount, createExpense, put } from "./data.ts";

type Device = { timezoneId: string; locale: string };

/** Someone who has just arrived, on a device of somewhere, where nobody else has been. */
async function newcomer(admin: Parameters<typeof addPerson>[0], playwright: PlaywrightWorkerArgs["playwright"], browser: Browser, baseURL: string, device: Device) {
  const { api } = await addPerson(admin, playwright, baseURL);
  const context = await browser.newContext({ baseURL, storageState: { cookies: (await api.storageState()).cookies, origins: [] }, ...device });
  return { api, page: await context.newPage() };
}

const MEXICO = { country: "MX", currency: "MXN", zone: "America/Mexico_City", numbers: "point", tax: null };

test("someone new in Chile is offered Chile, and counts without cents nor tax", async ({ page: admin, playwright, browser, baseURL }, info) => {
  const { page } = await newcomer(admin.request, playwright, browser, baseURL!, { timezoneId: "America/Santiago", locale: "es-CL" });
  await page.goto("/");
  await expect(page.getByText("Chile, peso chileno, con la hora de Santiago.")).toBeVisible();
  await page.waitForTimeout(450);
  await page.screenshot({ path: `screenshots/${info.project.name}-region-proposal.png` });
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  await page.getByRole("button", { name: "Sí, ahí" }).click();
  await expect(page.getByRole("heading", { name: "¿Dónde llevas tus cuentas?" })).toHaveCount(0);

  await page.goto("/cuentas");
  await page.getByRole("button", { name: "Agregar cuenta" }).click();
  const sheet = page.getByRole("dialog");
  await expect(sheet.getByLabel("Moneda")).toHaveValue("CLP");
  await expect(sheet.getByRole("checkbox")).toHaveCount(0);
  await sheet.getByLabel("Nombre").fill("Banco de prueba");
  await sheet.getByLabel("Saldo inicial").pressSequentially("150000,75");
  await expect(sheet.getByLabel("Saldo inicial")).toHaveValue("15.000.075");
  await sheet.getByLabel("Saldo inicial").fill("150000");
  await sheet.getByRole("button", { name: "Guardar cuenta" }).click();
  await expect(page.getByRole("link", { name: /Banco de prueba/ })).toContainText("$ 150.000");
});

test("someone in Colombia is not asked for anything", async ({ page }) => {
  await page.goto("/finanzas");
  await expect(page.getByRole("link", { name: /País y moneda/ })).toContainText("Colombia, pesos");
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "¿Dónde llevas tus cuentas?" })).toHaveCount(0);
});

test("changing the country changes how everything is written, at once and when it opens again", async ({ page: admin, playwright, browser, baseURL }, info) => {
  const { api, page } = await newcomer(admin.request, playwright, browser, baseURL!, { timezoneId: "America/Bogota", locale: "es-CO" });
  const account = await createAccount(api, "Banco de prueba", 1_250_000.5);
  // Of yesterday: it may still be that day in Mexico.
  await createExpense(api, account, 1_000, "Pan", { date: addDays(today(), -1) });
  await page.goto("/finanzas");
  await page.getByRole("link", { name: /País y moneda/ }).click();
  await page.waitForTimeout(450);
  await page.screenshot({ path: `screenshots/${info.project.name}-region.png`, fullPage: true });
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  await page.getByLabel("País").selectOption("México");
  await expect(page.getByLabel("Moneda principal")).toHaveValue("MXN");
  await expect(page.getByLabel("Zona horaria")).toHaveValue("America/Mexico_City");
  await expect(page.getByLabel("Números")).toHaveValue("point");
  await expect(page.getByLabel("Impuesto por transacción")).not.toBeChecked();
  await page.getByRole("button", { name: "Guardar" }).click();
  await expect(page.getByText("País y moneda guardados")).toBeVisible();
  // What it had stays in the currency of its account.
  for (let i = 0; i < 2; i++) {
    await page.goto("/cuentas");
    await expect(page.getByRole("link", { name: /Banco de prueba/ })).toContainText("COP 1,249,000.50");
  }
});

test("the tax is called and costs what each person says", async ({ page: admin, playwright, browser, baseURL }) => {
  const { api, page } = await newcomer(admin.request, playwright, browser, baseURL!, { timezoneId: "America/Lima", locale: "es-PE" });
  await createAccount(api, "Banco de prueba", 1_000_000, "PEN", true);
  await page.goto("/pais");
  await expect(page.getByLabel("País")).toHaveValue("PE");
  await page.getByLabel("Impuesto por transacción").check();
  await page.getByRole("button", { name: "Guardar" }).click();
  await expect(page.getByText("Escribe cómo se llama.")).toBeVisible();
  await page.getByLabel("Nombre").fill("ITF");
  await page.getByLabel("Porcentaje").fill("0.5");
  await page.getByRole("button", { name: "Guardar" }).click();
  await expect(page.getByText("País y moneda guardados")).toBeVisible();
  await page.goto("/");
  await page.getByRole("button", { name: /^Registrar/ }).first().click();
  const form = page.getByRole("dialog").or(page.locator(".record-panel")).first();
  await form.getByLabel("Monto en soles").fill("100000");
  await form.getByLabel("Sumar el ITF").check();
  await form.getByRole("button", { name: "Guardar gasto" }).click();
  await page.goto("/cuentas");
  await expect(page.getByRole("link", { name: /Banco de prueba/ })).toContainText("S/ 899,500");
});

test("the totals add up to the main currency", async ({ page: admin, playwright, browser, baseURL }) => {
  const { api, page } = await newcomer(admin.request, playwright, browser, baseURL!, { timezoneId: "America/Mexico_City", locale: "es-MX" });
  await put(api, "/region", MEXICO);
  await createAccount(api, "Pesos", 1_000, "MXN");
  await createAccount(api, "Euros", 100, "EUR");
  await page.goto("/inversiones");
  await page.getByRole("button", { name: "Escribir la del euro" }).click();
  await page.getByRole("dialog").getByLabel("Pesos por euro").fill("20.5");
  await page.getByRole("dialog").getByRole("button", { name: "Guardar" }).click();
  await expect(page.getByText(/Euro a \$\s20\.5/)).toBeVisible();
  await page.goto("/");
  await expect(page.getByText("Todo en pesos").locator("..")).toContainText("$ 3,050");
});
