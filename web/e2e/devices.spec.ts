import { expect, test } from "@playwright/test";
import { PASSWORD, unique } from "./data.ts";

test("closes the session of a phone from the settings", async ({ page, playwright, baseURL }) => {
  const name = `Phone ${unique()}`;
  const phone = await playwright.request.newContext({ baseURL: baseURL! });
  expect((await phone.post("/api/session", { data: { password: PASSWORD, device: name } })).ok()).toBe(true);
  expect((await phone.get("/api/accounts")).status()).toBe(200);
  await page.goto("/mi-cuenta");
  await page.getByRole("button", { name: `Cerrar la sesión de ${name}` }).click();
  await expect(page.getByText("Sesión cerrada")).toBeVisible();
  await expect(page.getByText(name)).toHaveCount(0);
  expect((await phone.get("/api/accounts")).status()).toBe(401);
  await phone.dispose();
});
