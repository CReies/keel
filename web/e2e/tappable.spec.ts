import { expect, test, type Page } from "@playwright/test";
import { addDays, today } from "../src/shared/lib/dates.ts";
import { createAccount, createCard, createCdt, createExpense, createGoal, createLoan, createSchedule, createStock, setBudget, unique } from "./data.ts";

/** Presses an empty point of the row that has the text: its lower right corner, far from the name. */
async function pressCorner(page: Page, row: string, text: string) {
  const box = page.locator(row).filter({ hasText: text }).first();
  await box.scrollIntoViewIfNeeded();
  const { width, height } = (await box.boundingBox())!;
  await box.click({ position: { x: width - 6, y: height - 6 } });
}

test("a row or a card opens from any point of it", async ({ page }) => {
  const m = unique();
  const api = page.request;
  const bank = await createAccount(api, `Bank ${m}`, 5_000_000);
  await createCard(api, `Card ${m}`, 8_000_000);
  await createStock(api, `Exchange ${m}`, `Cement ${m}`, "10", 400_000);
  await createCdt(api, `North ${m}`, `CDT ${m}`, 1_000_000, today(), addDays(today(), 90));
  await createGoal(api, `Trip ${m}`, 1_000_000, { [bank]: 200_000 });
  await createLoan(api, `Friend ${m}`, "lent", 300_000);
  await createSchedule(api, bank, `Gym ${m}`, 90_000, { start: addDays(today(), 5) });
  await setBudget(api, "comida", 500_000);

  for (const [path, row, text, heading] of [
    ["/inversiones", ".platform > .line", `Exchange ${m}`, `Exchange ${m}`],
    ["/inversiones", ".agenda-row", `Cement ${m}`, `Cement ${m}`],
    ["/inversiones", ".agenda-row", `CDT ${m}`, `CDT ${m}`],
    ["/tarjetas", ".card-row", `Card ${m}`, `Card ${m}`],
    ["/objetivos", ".agenda-row", `Trip ${m}`, `Trip ${m}`],
    ["/prestamos", ".agenda-row", `Friend ${m}`, `Friend ${m}`],
    ["/programados", ".schedules .agenda-row", `Gym ${m}`, `Gym ${m}`],
    ["/cuotas", ".agenda-row", `Card ${m}`, `Card ${m}`],
    ["/", ".sum .line", `Bank ${m}`, `Bank ${m}`],
  ] as const) {
    await test.step(`${path}: ${text}`, async () => {
      await page.goto(path);
      await pressCorner(page, row, text);
      await expect(page.getByRole("heading", { level: 1, name: heading })).toBeVisible();
    });
  }
  await page.goto("/presupuestos");
  await pressCorner(page, ".budgets .agenda-row", "Comida");
  await expect(page.getByRole("dialog")).toBeVisible();
});

test("what a row can do on its own does not open it", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 5_000_000);
  await createSchedule(page.request, bank, `Rent ${m}`, 900_000);
  await page.goto("/programados");
  await page.getByRole("button", { name: new RegExp(`^Confirmar.*Rent ${m}`) }).first().click();
  await expect(page.getByRole("dialog")).toBeVisible();
  expect(new URL(page.url()).pathname).toBe("/programados");
});

test("on a computer, a movement opens from any of its columns", async ({ page, isMobile }) => {
  test.skip(isMobile, "There the whole row is already a button");
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 5_000_000);
  await createExpense(page.request, bank, 12_000, `Bread ${m}`);
  await page.goto("/movimientos");
  const row = page.getByRole("row").filter({ hasText: `Bread ${m}` });
  await row.getByRole("checkbox").check();
  await expect(page.getByRole("dialog")).toBeHidden();
  await row.getByText(`Bank ${m}`).click();
  await expect(page.getByRole("dialog").getByLabel("Descripción")).toHaveValue(`Bread ${m}`);
});
