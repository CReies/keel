import { expect, test } from "@playwright/test";
import { PASSWORD, seed } from "./data.ts";
import { plugin } from "./files.ts";

test("first use: creates the password with the code and logs in", async ({ page }, info) => {
  await page.goto("/");
  await page.getByLabel("Código de primer uso").fill("0000000000");
  await page.getByLabel("Contraseña", { exact: true }).fill(PASSWORD);
  await page.getByRole("button", { name: "Crear contraseña" }).click();
  await expect(page.getByRole("alert")).toContainText("El código no es correcto");
  await page.getByLabel("Código de primer uso").fill(process.env.KEEL_CODE!);
  await page.getByRole("button", { name: "Crear contraseña" }).click();
  await expect(page.getByRole("heading", { name: "Empieza por tus cuentas" })).toBeVisible();
  await page.screenshot({ path: `screenshots/empty-${info.config.metadata.port}.png` });
  await seed(page.request);
  expect((await page.request.post("/api/plugins/file", { data: plugin() })).ok()).toBe(true);
  await page.context().storageState({ path: info.config.metadata.session });
});
