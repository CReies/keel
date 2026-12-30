import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";
import { put } from "./data.ts";

test("on the computer, the bubble opens a new chat over any page", async ({ page }, info) => {
  await put(page.request, "/assistant", {
    provider: "compatible", url: process.env.KEEL_MODEL!, model: "made-up", key: "made-up-key", reads_images: true,
    price: { input: 100_000, cached: 10_000, output: 500_000 },
    voice: { url: process.env.KEEL_MODEL!, model: "listener", price: 4_500 }, monthly_limit: 5_000_000, keep_days: null, accepted: true,
  });
  await page.goto("/cuentas");
  const bubble = page.getByRole("button", { name: /^Chat con / });
  if (info.project.name !== "desktop") return expect(bubble).toHaveCount(0);

  await bubble.click();
  const panel = page.getByRole("dialog", { name: "Banker" });
  const message = panel.getByLabel("Mensaje", { exact: true });
  await expect(message).toBeFocused();
  await expect(panel.getByRole("button", { name: "Grabar una nota de voz" })).toBeVisible();
  await expect(panel.getByRole("button", { name: "Agregar una foto" })).toBeVisible();
  await message.fill("How much did I spend?");
  await message.press("Enter");
  await expect(panel.locator(".message.user")).toHaveCount(1);
  await expect(panel.locator(".message:not(.user)")).toHaveCount(1);
  await expect(panel.locator(".thinking")).toHaveCount(0);
  await page.waitForFunction(() => document.getAnimations().every((a) => a.playState !== "running"));
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  await page.screenshot({ path: `screenshots/${info.project.name}-bubble.png` });

  // The page behind still works, and the chat stays.
  await page.getByRole("link", { name: "Calendario" }).click();
  await expect(panel.locator(".message.user")).toHaveCount(1);

  // Closed and opened again, it is another one.
  await message.press("Escape");
  await expect(panel).toHaveCount(0);
  await expect(bubble).toBeFocused();
  await bubble.click();
  await expect(message).toBeFocused();
  await expect(panel.locator(".message")).toHaveCount(0);

  // The whole page has the same conversation, and no bubble.
  await message.fill("And yesterday?");
  await message.press("Enter");
  await expect(panel.locator(".message.user")).toHaveCount(1);
  await panel.getByRole("link", { name: "Ver completo" }).click();
  await expect(page).toHaveURL(/\/banker\?c=/);
  await expect(page.locator(".message.user")).toHaveText(/And yesterday/);
  await expect(bubble).toHaveCount(0);
});
