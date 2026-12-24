import { expect, test, type Page } from "@playwright/test";
import { createAccount, createExpense, setBudget, unique } from "./data.ts";

const money = (text: string) => new RegExp(`\\$\\s${text.replaceAll(".", "\\.")}(?![.,]?\\d)`);
/** The open form. The notices are dialogs too. */
const dialog = (page: Page) => page.locator(".sheet");
/** In euros: no other test spends in that currency. */
const section = (page: Page) => page.getByRole("region", { name: "Presupuestos en euros" });

test("a budget shows what is left, warns when it is exceeded and is removed", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Euro ${m}`, 5_000, "EUR");
  await createExpense(page.request, account, 60, `Books ${m}`, { category_id: "educacion" });
  await page.goto("/presupuestos");
  await page.getByRole("button", { name: "Agregar presupuesto" }).click();
  await dialog(page).getByRole("button", { name: "Guardar presupuesto" }).click();
  await expect(dialog(page).getByText("Elige una categoría.")).toBeVisible();
  await dialog(page).getByLabel("Categoría").selectOption("educacion");
  await dialog(page).getByLabel("Moneda").selectOption({ label: "Euros" });
  await dialog(page).getByLabel("Al mes").fill("100");
  await dialog(page).getByRole("button", { name: "Guardar presupuesto" }).click();
  await expect(dialog(page)).toBeHidden();
  await expect(section(page).getByRole("listitem")).toContainText(/Quedan €\s40/);

  await createExpense(page.request, account, 75, `Course ${m}`, { category_id: "educacion" });
  await page.reload();
  await expect(section(page).getByRole("listitem")).toContainText(/Te pasaste por €\s35/);

  // The previous month is left as it was.
  await page.getByRole("button", { name: "Mes anterior" }).click();
  await expect(page).toHaveURL(/mes=/);
  await expect(section(page)).toBeHidden();
  await page.getByRole("button", { name: "Mes siguiente" }).click();
  await section(page).getByRole("button", { name: /^Editar el presupuesto/ }).click();
  await dialog(page).getByRole("button", { name: /^Quitar desde/ }).click();
  await expect(section(page)).toBeHidden();
});

test("the subcategories cannot exceed their category", async ({ page }) => {
  await createAccount(page.request, `Local ${unique()}`, 100_000);
  await setBudget(page.request, "transporte", null);
  await setBudget(page.request, "cotidianos", 500_000);
  await page.goto("/presupuestos");
  await page.getByRole("button", { name: "Agregar presupuesto" }).click();
  await dialog(page).getByLabel("Categoría").selectOption("transporte");
  await dialog(page).getByLabel("Al mes").fill("500001");
  await dialog(page).getByRole("button", { name: "Guardar presupuesto" }).click();
  await expect(dialog(page).getByRole("alert")).toContainText("no pueden sumar más");
  await dialog(page).getByLabel("Al mes").fill("200000");
  await dialog(page).getByRole("button", { name: "Guardar presupuesto" }).click();
  await expect(dialog(page)).toBeHidden();
  await expect(page.getByRole("listitem").filter({ hasText: "Transporte" })).toContainText(money("200.000"));
  await setBudget(page.request, "transporte", null);
  await setBudget(page.request, "cotidianos", null);
});
