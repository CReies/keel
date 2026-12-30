import { expect, test } from "@playwright/test";
import { today, addDays } from "../src/shared/lib/dates.ts";
import { createAccount, createExpense, unique, balance } from "./data.ts";

test("finds a duplicate, reconciles and warns if something earlier changes", async ({ page }) => {
  const m = unique();
  const account = `Balanced ${m}`;
  const id = await createAccount(page.request, account, 100_000);
  await createExpense(page.request, id, 20_000, `Double ${m}`);
  await createExpense(page.request, id, 20_000, `Double ${m}`);
  await page.goto(`/cuenta?id=${id}`);
  const bank = page.getByLabel("¿Cuánto dice el banco?");
  await bank.fill("80000");
  await expect(page.getByText("Está dos veces")).toBeVisible();
  await page.getByRole("button", { name: /^Eliminar el del/ }).click();
  await expect(page.getByText("Movimiento eliminado")).toBeVisible();
  await expect(page.getByText("Coincide con el banco.")).toBeVisible();
  await page.getByRole("button", { name: /^Cuadrar al/ }).click();
  await expect(page.getByText("Cuenta cuadrada")).toBeVisible();
  await expect(page.getByText("Ya está cuadrada a esta fecha.")).toBeVisible();

  // Keel dates in seconds: within the same second as the closing there is no telling what came later.
  await page.waitForTimeout(1100);
  await createExpense(page.request, id, 1_000, `Late ${m}`, { date: addDays(today(), -3) });
  await page.reload();
  await expect(page.getByRole("alert")).toContainText("después de cuadrar la cuenta");
  await expect(page.getByRole("alert")).toContainText(`Late ${m}`);
  await page.getByRole("button", { name: "Revisar esa fecha" }).click();
  await expect(bank).toHaveValue("80.000");
  await page.getByText("Fechas cuadradas").click();
  await page.getByRole("button", { name: /^Quitar el cuadre/ }).click();
  await expect(page.getByText("Cuadre quitado")).toBeVisible();
  await expect(page.getByRole("alert")).toBeHidden();
});

test("adjusts the difference, undoes it and verifies transactions", async ({ page }) => {
  const m = unique();
  const account = `Ajuste ${m}`;
  const id = await createAccount(page.request, account, 50_000);
  await createExpense(page.request, id, 7_000, `Juice ${m}`);
  await page.goto(`/cuenta?id=${id}`);
  await page.getByLabel("¿Cuánto dice el banco?").fill("42345");
  await page.getByRole("button", { name: "Ajustar la diferencia" }).click();
  await expect(page.getByText("Ajuste guardado")).toBeVisible();
  await expect(page.getByText("Coincide con el banco.")).toBeVisible();
  expect(await balance(page, account)).toBe(42_345);
  await page.getByRole("button", { name: "Deshacer" }).click();
  await expect(page.getByText("Ajuste eliminado")).toBeVisible();
  expect(await balance(page, account)).toBe(43_000);
  await page.getByRole("checkbox", { name: new RegExp(`Juice ${m}`) }).click();
  await expect(page.getByText("Movimiento verificado", { exact: true })).toBeVisible();
  await expect(page.getByText("Todos los movimientos están verificados.")).toBeVisible();
});

test("on a card the debt is typed as positive", async ({ page }) => {
  const id = await createAccount(page.request, `Tarjeta ${unique()}`, -350_000, "COP", false, "card");
  await page.goto(`/cuenta?id=${id}`);
  await page.getByLabel("¿Cuánto debes según el banco?").fill("350000");
  await expect(page.getByText("Coincide con el banco.")).toBeVisible();
});

test("splits an expense between categories and reopens it split", async ({ page }) => {
  const m = unique();
  const account = `Divided ${m}`;
  await createAccount(page.request, account, 100_000);
  await page.goto("/");
  await page.getByRole("button", { name: /^Registrar/ }).click();
  const sheet = page.getByRole("dialog");
  await sheet.getByLabel(/^Monto en/).fill("30000");
  await sheet.getByLabel("Cuenta").selectOption({ label: account });
  await sheet.getByLabel("Descripción").fill(`Mixed ${m}`);
  await sheet.getByText("Más detalles").click();
  await sheet.getByRole("button", { name: "Dividir entre categorías" }).click();
  await sheet.getByLabel("Categoría de la parte 1").selectOption({ label: "Mercado" });
  await sheet.getByLabel("Monto de la parte 1").fill("18000");
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(sheet.getByText("Escribe el monto de cada parte.")).toBeVisible();
  await sheet.getByLabel("Categoría de la parte 2").selectOption({ label: "Salud" });
  await sheet.getByLabel("Monto de la parte 2").fill("12000");
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("Gasto guardado")).toBeVisible();
  expect(await balance(page, account)).toBe(70_000);
  await page.goto(`/movimientos?text=${m}`);
  await page.getByRole("button", { name: new RegExp(`Mixed ${m}`) }).click();
  await expect(sheet.getByLabel("Monto de la parte 2")).toHaveValue("12.000");
});

test("a refund adds to the account", async ({ page }) => {
  const account = `Devuelta ${unique()}`;
  await createAccount(page.request, account, 10_000);
  await page.goto("/");
  await page.getByRole("button", { name: /^Registrar/ }).click();
  const sheet = page.getByRole("dialog");
  await sheet.getByLabel(/^Monto en/).fill("5000");
  await sheet.getByLabel("Cuenta").selectOption({ label: account });
  await sheet.getByText("Más detalles").click();
  await sheet.getByLabel("Es una devolución").check();
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("Gasto guardado")).toBeVisible();
  expect(await balance(page, account)).toBe(15_000);
});

test("the open form stays usable when a delayed account list arrives empty", { tag: "@server" }, async ({ page }) => {
  const { promise, resolve } = Promise.withResolvers<void>();
  await page.route("**/api/accounts", async (route) => {
    await promise;
    await route.fulfill({ json: [] });
  });
  await page.goto("/movimientos");
  await page.getByRole("button", { name: /^Registrar/ }).first().click();
  const form = page.getByRole("dialog", { name: "Registrar" });
  await expect(form).toBeVisible();
  resolve();
  await expect(form.getByRole("link", { name: "Ir a cuentas" })).toBeVisible();
});
