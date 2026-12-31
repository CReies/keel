import { expect, test, type Page } from "@playwright/test";
import { createExpense, put } from "./data.ts";
import { addDays, today } from "../src/shared/lib/dates.ts";

// There is room for the page and the form.
test.use({ viewport: { width: 1720, height: 900 } });
test.skip(({ isMobile }) => isMobile, "Only on a computer");

const panel = (page: Page) => page.locator("aside.panel");
const amount = (page: Page) => panel(page).getByLabel("Monto en pesos");
const row = (page: Page, name: string) => page.getByRole("row").filter({ has: page.getByRole("button", { name, exact: true }) });
const unsaved = (page: Page) => page.getByRole("alertdialog", { name: "Tienes cambios sin guardar." });

async function threeExpenses(page: Page, mark: string) {
  const api = page.request;
  const accounts = (await (await api.get("/api/accounts")).json()) as { id: string; kind: string; currency: string }[];
  const { id } = accounts.find((a) => a.kind === "bank" && a.currency === "COP")!;
  // In order, the first one is the newest.
  for (const [i, n] of ["one", "two", "three"].entries()) await createExpense(api, id, 10_000 * (i + 1), `${mark} ${n}`, { date: addDays(today(), -i) });
  await page.goto(`/movimientos?text=${mark}`);
  await expect(row(page, `${mark} one`)).toBeVisible();
}

test("the list and what is chosen in it are side by side", async ({ page }) => {
  await threeExpenses(page, "Beside");
  await expect(panel(page).getByRole("heading", { name: "Registrar" })).toBeVisible();
  // It does not take the focus from whoever only came to look.
  await expect(amount(page)).not.toBeFocused();

  await row(page, "Beside one").getByRole("cell").nth(3).click();
  await expect(panel(page).getByRole("heading", { name: "Editar gasto" })).toBeVisible();
  await expect(amount(page)).toHaveValue("10.000");
  await expect(row(page, "Beside one")).toHaveAttribute("aria-current", "true");
  await expect(page.locator(".sheet")).toHaveCount(0);

  await page.keyboard.press("ArrowDown");
  await expect(amount(page)).toHaveValue("20.000");
  await page.keyboard.press("ArrowDown");
  await expect(amount(page)).toHaveValue("30.000");
  await page.keyboard.press("ArrowUp");
  await expect(amount(page)).toHaveValue("20.000");
  // From the keyboard one goes in to write, and comes back.
  await page.keyboard.press("Enter");
  await expect(amount(page)).toHaveValue("20.000");
  await page.keyboard.press("Escape");
  await expect(panel(page).getByRole("heading", { name: "Registrar" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Beside two", exact: true })).toBeFocused();
});

test("what was not saved is not lost without asking", async ({ page }) => {
  await threeExpenses(page, "Unsaved");
  const description = panel(page).getByLabel("Descripción");
  await row(page, "Unsaved one").getByRole("cell").nth(3).click();
  await description.fill("Unsaved changed");
  await row(page, "Unsaved two").getByRole("cell").nth(3).click();
  await expect(unsaved(page)).toBeVisible();
  await page.getByRole("button", { name: "Seguir editando" }).click();
  await expect(unsaved(page)).toHaveCount(0);
  await expect(description).toHaveValue("Unsaved changed");

  // Neither going to another page, nor with a smaller window.
  await page.getByRole("link", { name: "Cuentas" }).click();
  await expect(unsaved(page)).toBeVisible();
  await expect(page).toHaveURL(/movimientos/);
  await page.getByRole("button", { name: "Seguir editando" }).click();
  await page.setViewportSize({ width: 1400, height: 900 });
  await expect(description).toHaveValue("Unsaved changed");
  await page.setViewportSize({ width: 1720, height: 900 });

  await panel(page).getByRole("button", { name: "Guardar gasto" }).click();
  await expect(row(page, "Unsaved changed")).toBeVisible();
  await expect(panel(page).getByRole("heading", { name: "Registrar" })).toBeVisible();

  await row(page, "Unsaved two").getByRole("cell").nth(3).click();
  await description.fill("Something else");
  await page.getByRole("link", { name: "Cuentas" }).click();
  await page.getByRole("button", { name: "Descartar" }).click();
  await expect(page).toHaveURL(/cuentas/);
  await page.goBack();
  await expect(row(page, "Unsaved two")).toBeVisible();
});

test("one is recorded after another, and what the list deletes is not left open", async ({ page }) => {
  await threeExpenses(page, "Series");
  await page.keyboard.press("n");
  await expect(amount(page)).toBeFocused();
  for (const n of ["four", "five"]) {
    await page.keyboard.type("7000");
    await panel(page).getByLabel("Descripción").fill(`Series ${n}`);
    await page.keyboard.press("Enter");
    await expect(row(page, `Series ${n}`)).toBeVisible();
    await expect(amount(page)).toBeFocused();
    await expect(amount(page)).toHaveValue("");
  }
  await row(page, "Series five").getByRole("cell").nth(3).click();
  await expect(panel(page).getByRole("heading", { name: "Editar gasto" })).toBeVisible();
  await row(page, "Series five").getByRole("checkbox").check();
  await page.locator(".batch").getByRole("button", { name: "Eliminar" }).click();
  await expect(row(page, "Series five")).toHaveCount(0);
  await expect(page.getByText("Eliminaste 1 movimiento.")).toBeVisible();
  await expect(panel(page).getByRole("heading", { name: "Registrar" })).toBeVisible();
});

test("a proposal of the Banker is reviewed beside the chat, that does not move", async ({ page }) => {
  await put(page.request, "/assistant", {
    provider: "compatible", url: process.env.KEEL_MODEL, model: "made-up", key: "made-up-key", reads_images: true,
    price: { input: 100_000, cached: 10_000, output: 500_000 }, voice: null, monthly_limit: 5_000_000, keep_days: null, accepted: true,
  });
  const accounts = (await (await page.request.get("/api/accounts")).json()) as { name: string; kind: string; currency: string }[];
  const { name } = accounts.find((a) => a.kind === "bank" && a.currency === "COP")!;
  await page.goto("/banker");
  await expect(panel(page).getByRole("link", { name: /Contárselo al Banker/ })).toHaveCount(0);
  await page.getByLabel("Mensaje", { exact: true }).fill(`Almuerzo 25000 from ${name}`);
  await page.getByRole("button", { name: "Enviar" }).click();
  const proposal = page.locator(".proposal");
  const edit = proposal.getByRole("button", { name: "Editar" });
  await expect(edit).toBeVisible();
  const before = await edit.boundingBox();
  await edit.click();
  await expect(panel(page).getByRole("heading", { name: "Revisar propuesta" })).toBeVisible();
  expect(await edit.boundingBox()).toEqual(before);
  await panel(page).getByRole("button", { name: "Confirmar gasto" }).click();
  await expect(page.getByText("Gasto guardado")).toBeVisible();
  await expect(panel(page).getByRole("heading", { name: "Registrar" })).toBeVisible();

  // Answered in the chat, there is nothing left to review.
  await page.getByLabel("Mensaje", { exact: true }).fill(`Bread 9000 from ${name}`);
  await page.getByRole("button", { name: "Enviar" }).click();
  await proposal.last().getByRole("button", { name: "Editar" }).click();
  await expect(panel(page).getByRole("heading", { name: "Revisar propuesta" })).toBeVisible();
  await proposal.last().getByRole("button", { name: "Cancelar" }).click();
  await expect(panel(page).getByRole("heading", { name: "Registrar" })).toBeVisible();
});

// On New Year's Eve the theme of the seasons draws the ground, which takes room.
for (const day of ["2027-01-15", "2026-12-31"]) test(`what fits in the window does not scroll, ${day}`, async ({ page }) => {
  await page.clock.setSystemTime(new Date(`${day}T15:00:00-05:00`));
  await put(page.request, "/assistant", {
    provider: "compatible", url: process.env.KEEL_MODEL, model: "made-up", key: "made-up-key", reads_images: true,
    price: { input: 100_000, cached: 10_000, output: 500_000 }, voice: null, monthly_limit: 5_000_000, keep_days: null, accepted: true,
  });
  const extra = () => page.evaluate(() => document.documentElement.scrollHeight - innerHeight);
  const look = (theme: string) => page.request.put("/api/look", { data: { changes: [{ key: "active", value: { theme }, ago: 0 }] } });
  try {
    for (const theme of ["seasons", "keel"]) {
      expect((await look(theme)).ok()).toBe(true);
      for (const width of [1360, 1720]) {
        await page.setViewportSize({ width, height: 900 });
        await page.goto("/banker");
        // The look arrives after the page.
        await expect(page.locator(':root[data-look="seasons"]')).toHaveCount(theme === "seasons" ? 1 : 0);
        const box = page.locator(".composer-place");
        await expect(box).toBeVisible();
        expect.soft(await extra(), `Banker, ${theme}, ${width}`).toBe(0);
        const { y, height } = (await box.boundingBox())!;
        expect.soft(y + height).toBeLessThanOrEqual(900);
        await page.goto("/movimientos?text=nothing-like-this");
        await expect(page.getByText("Ningún movimiento coincide")).toBeVisible();
        expect.soft(await extra(), `Movimientos, ${theme}, ${width}`).toBe(0);
      }
    }
  } finally {
    await look("keel");
  }
});
