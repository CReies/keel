import { expect, test } from "@playwright/test";
import { createAccount, createGoal, unique } from "./data.ts";

declare global {
  interface Window {
    refused: string[];
  }
}

/** The server does not let the page load or paint anything written from outside it. */
test("the page does nothing that its own policy refuses, not even when it celebrates", async ({ page }) => {
  await page.emulateMedia({ reducedMotion: "no-preference" });
  await page.addInitScript(() => {
    window.refused = [];
    document.addEventListener("securitypolicyviolation", (e) => window.refused.push(`${e.violatedDirective} ${e.sourceFile}`));
  });
  const m = unique();
  await createAccount(page.request, `Bank ${m}`, 500_000);
  const goal = await createGoal(page.request, `Trip ${m}`, 200_000);
  for (const path of ["/", "/movimientos", "/calendario", "/apariencia", "/asistente", "/plugins", `/objetivo?id=${goal}`]) {
    await page.goto(path);
    await expect(page.getByRole("heading").first()).toBeVisible();
    expect(await page.evaluate(() => window.refused), path).toEqual([]);
  }
  await page.getByRole("button", { name: "Asignar dinero" }).click();
  await page.locator(".sheet").getByLabel(`Bank ${m}`, { exact: true }).fill("200000");
  await page.locator(".sheet").getByRole("button", { name: "Guardar reparto" }).click();
  await expect(page.locator('span[style*="58%"]').first()).toBeAttached();
  expect(await page.evaluate(() => window.refused)).toEqual([]);
});
