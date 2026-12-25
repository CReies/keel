import { expect, test } from "@playwright/test";
import { readFile } from "node:fs/promises";
import { createAccount, createExpense, unique } from "./data.ts";

test("exports what the filter shows", async ({ page, isMobile }) => {
  const m = unique();
  const id = await createAccount(page.request, `Exported ${m}`, 0);
  for (const n of [1, 2]) await createExpense(page.request, id, n * 1000 + 0.5, `Row ${m} ${n}`, { category_id: "mercado" });
  await page.goto(`/movimientos?text=${m}`);
  await expect(page.getByText(new RegExp(`Row ${m} \\d`))).toHaveCount(2);
  if (isMobile) await page.getByRole("button", { name: /^Filtros/ }).click();
  const [download] = await Promise.all([page.waitForEvent("download"), page.getByRole("link", { name: "Exportar a CSV" }).click()]);
  expect(download.suggestedFilename()).toMatch(/^keel-movimientos-\d{4}-\d\d-\d\d\.csv$/);
  const lines = (await readFile(await download.path(), "utf8")).trim().split("\n");
  expect(lines[0]).toContain("Fecha;Tipo;Cuenta;Moneda;Monto;Categoría");
  expect(lines).toHaveLength(3);
  expect(lines[1]).toContain(`;Gasto;Exported ${m};COP;-2000,50;Gastos cotidianos;Mercado;Row ${m} 2;`);
});

test("copies everything and downloads the copy", async ({ page }) => {
  await page.goto("/datos");
  await expect(page.getByRole("link", { name: "Exportar movimientos" })).toHaveAttribute("href", "/api/transactions/export");
  await page.getByRole("button", { name: "Copiar ahora" }).click();
  await expect(page.getByText("Copia guardada")).toBeVisible();
  const [download] = await Promise.all([page.waitForEvent("download"), page.getByRole("link", { name: "Descargar la última" }).click()]);
  expect(download.suggestedFilename()).toMatch(/^keel-\d{4}-\d\d-\d\d\.db$/);
  expect((await readFile(await download.path())).subarray(0, 15).toString()).toBe("SQLite format 3");
});

/** Cancels at the last step: deleting would empty what the other tests use. The server's test deletes. */
test("deleting every transaction asks twice", async ({ page }) => {
  const m = unique();
  const id = await createAccount(page.request, `Kept ${m}`, 0);
  await createExpense(page.request, id, 1000, `Stays ${m}`, { category_id: "mercado" });
  let asked = 0;
  page.on("request", (r) => void (r.url().endsWith("/transactions/delete-all") && asked++));
  await page.goto("/datos");
  await page.getByRole("button", { name: "Eliminar todos los movimientos" }).click();
  await page.getByRole("button", { name: "Continuar" }).click();
  await expect(page.getByRole("button", { name: "Sí, eliminar todos" })).toBeVisible();
  await page.getByRole("button", { name: "Cerrar" }).click();
  await expect(page.getByRole("button", { name: "Sí, eliminar todos" })).toBeHidden();
  expect(asked).toBe(0);
  await page.goto(`/movimientos?text=${m}`);
  await expect(page.getByText(`Stays ${m}`)).toBeVisible();
});
