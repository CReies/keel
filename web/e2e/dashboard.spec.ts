import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";
import { addDays, monthOffset, today } from "../src/shared/lib/dates.ts";
import { createAccount, createExpense, unique } from "./data.ts";

test("the charts read each day and lead to its transactions", async ({ page }) => {
  const m = unique();
  const id = await createAccount(page.request, `Chart ${m}`, 1_000_000);
  const month = monthOffset(today(), -2);
  const day = (n: number) => addDays(month, n - 1);
  await createExpense(page.request, id, 40_000, `Book ${m}`, { date: day(3), category_id: "educacion" });
  await createExpense(page.request, id, 10_000, `Pencil ${m}`, { date: day(5), category_id: "educacion" });
  await page.goto(`/?desde=${month}&hasta=${day(6)}&fechas=`);
  const line = page.getByRole("slider", { name: "Día del gasto acumulado" });
  await expect(line).toHaveAttribute("aria-valuetext", /50\.000/);
  await line.focus();
  await page.keyboard.press("ArrowLeft");
  await page.keyboard.press("ArrowLeft");
  await expect(line).toHaveAttribute("aria-valuetext", /40\.000/);
  await expect(page.getByText("Sin gastos ese día.")).toBeVisible();
  await page.keyboard.press("ArrowLeft");
  await page.getByRole("link", { name: /^Ver ese día/ }).click();
  await expect(page.getByText(`Book ${m}`)).toBeVisible();
  await expect(page.getByText(`Pencil ${m}`)).toHaveCount(0);
  await page.goBack();
  await expect(line).toBeVisible();

  // Touching the area chooses the day under the finger.
  const box = (await page.locator(".plot-area").first().boundingBox())!;
  await page.mouse.click(box.x + 2, box.y + box.height / 2);
  await expect(line).toHaveValue("0");
});

test("the period and its comparison change together and stay in the address", async ({ page }) => {
  await page.goto("/");
  const figures = page.locator(".month");
  await expect(figures.locator(".second-total").first()).toBeVisible();
  await page.getByLabel("Periodo", { exact: true }).selectOption("year");
  await expect(page.getByRole("heading", { name: `Gastos de ${today().slice(0, 4)}` })).toBeVisible();
  await page.getByRole("button", { name: "Año anterior" }).click();
  await expect(page.getByRole("heading", { name: `Gastos de ${Number(today().slice(0, 4)) - 1}` })).toBeVisible();
  await page.getByRole("button", { name: "Año siguiente" }).click();
  await page.getByLabel("Periodo", { exact: true }).selectOption("month");
  await page.getByLabel("Comparar con").selectOption("year");
  await expect(page).toHaveURL(/comparar=anio/);
  await page.reload();
  await expect(page.getByLabel("Comparar con")).toHaveValue("year");
  await page.getByLabel("Periodo", { exact: true }).selectOption("range");
  await page.getByLabel("Desde").fill(addDays(today(), -14));
  await expect(page.getByRole("heading", { name: /^Gastos del / })).toBeVisible();
  await expect(figures.locator(".category-bar").first()).toBeVisible();
});

test("the twelve months lead to income and expenses, and hide with the amounts", async ({ page }) => {
  await page.goto("/");
  const months = page.getByRole("slider", { name: "Mes de ingresos y gastos" });
  await expect(months).toHaveAttribute("aria-valuetext", /ingresos \$/);
  const chosen = page.getByRole("group", { name: "Mes elegido" }).first();
  await months.focus();
  await page.keyboard.press("Home");
  await page.keyboard.press("End");
  // In the first days of a month, the payroll is still in the one before.
  if (addDays(today(), -8).slice(0, 7) !== today().slice(0, 7)) await page.keyboard.press("ArrowLeft");
  await page.getByText("Ver los meses").first().click();
  await expect(page.getByRole("region", { name: "Tabla de los meses" }).first().getByRole("row").nth(2)).toBeVisible();
  await page.getByRole("button", { name: "Ocultar montos" }).click();
  await expect(months).toHaveAttribute("aria-valuetext", /monto oculto/);
  await expect(page.locator(".plot-axis").first()).toContainText("•••");
  await page.getByRole("button", { name: "Mostrar montos" }).click();
  await chosen.getByRole("link", { name: "Ingresos" }).click();
  await expect(page).toHaveURL(/kind=income/);
  await expect(page.getByText("Payroll").first()).toBeVisible();
});

for (const theme of ["light", "dark"] as const) {
  test(`dashboard with charts in ${theme} theme: accessible and without overflow`, async ({ page }, info) => {
    await page.addInitScript((t) => localStorage.setItem("keel-theme", t), theme);
    // Not the year: on its first day there is nothing to go through yet.
    await page.goto(`/?desde=${addDays(today(), -60)}&hasta=${today()}`);
    await expect(page.getByText("Ver los meses").first()).toBeVisible();
    await page.getByText("Ver los meses").first().click();
    await page.getByText("Ver los días").first().click();
    await page.waitForTimeout(450);
    await page.screenshot({ path: `screenshots/${info.project.name}-${theme}-panel-full.png`, fullPage: true });
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
    const r = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"]).analyze();
    expect(r.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`)).toEqual([]);
  });
}
