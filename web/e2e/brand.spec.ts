import { expect, test } from "@playwright/test";

const brand = "Keel, ir al inicio";

test("the name leads home and, if insisted on, sets sail once", async ({ page, isMobile }) => {
  await page.goto(isMobile ? "/" : "/ajustes");
  const link = page.getByRole("link", { name: brand });
  await link.click();
  await expect(page).toHaveURL("/");
  const before = await page.evaluate(() => history.length);
  await expect(page.locator(".voyage")).toHaveCount(0);
  await page.waitForTimeout(800);
  await link.click({ clickCount: 5, delay: 20 });
  await expect(page.locator(".voyage")).toBeVisible();
  expect(await page.evaluate(() => history.length)).toBe(before);
  // It is in the way of nothing, and leaves on its own.
  await page.getByRole("button", { name: /^Registrar/ }).click();
  await expect(page.locator(".sheet")).toBeVisible();
  await expect(page.locator(".voyage")).toHaveCount(0, { timeout: 12_000 });
});

test("with less motion, on the device or in Keel, it only greets", async ({ page }) => {
  const insist = async () => {
    await page.goto("/");
    await page.getByRole("link", { name: brand }).click({ clickCount: 5, delay: 20 });
    await expect(page.getByText("¡Buen viento y buena mar!")).toBeVisible();
    await expect(page.locator(".voyage")).toHaveCount(0);
  };
  await page.emulateMedia({ reducedMotion: "reduce" });
  await insist();
  await page.emulateMedia({ reducedMotion: "no-preference" });
  await page.addInitScript(() => localStorage.setItem("keel-effects", "off"));
  await insist();
});
