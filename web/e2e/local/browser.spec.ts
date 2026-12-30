import { expect, test, type Page } from "@playwright/test";
import { readFileSync } from "node:fs";

async function addAccount(page: Page, name: string, balance: string) {
  await page.goto("/cuentas");
  await page.getByRole("button", { name: "Agregar cuenta" }).click();
  await page.getByLabel("Nombre").fill(name);
  await page.getByLabel("Saldo inicial").fill(balance);
  await page.getByRole("button", { name: "Guardar cuenta" }).click();
  await expect(page.getByText("Cuenta guardada")).toBeVisible();
}

const account = (page: Page, name: string) => page.locator("main").getByRole("link", { name: new RegExp(name) });

async function downloadCopy(page: Page) {
  await page.goto("/datos");
  const [file] = await Promise.all([page.waitForEvent("download"), page.getByRole("button", { name: "Descargar una copia" }).click()]);
  expect(file.suggestedFilename()).toMatch(/^keel-\d{4}-\d\d-\d\d\.db$/);
  return readFileSync(await file.path());
}

async function putBack(page: Page, name: string, buffer: Buffer) {
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await page.locator("input[type=file]").setInputFiles({ name, mimeType: "application/octet-stream", buffer });
  await page.getByRole("button", { name: "Sí, reemplazar todo" }).click();
}

/** Nothing may leave the browser, and nothing may break. */
test.beforeEach(({ page }) => {
  page.on("pageerror", (e) => expect.soft(e.message).toBe(""));
  page.on("request", (r) => expect.soft(r.url()).toMatch(/^(http:\/\/127\.0\.0\.1:4790\/(?!api)|blob:|data:)/));
});

test("keeps in the browser what is recorded, without a server", async ({ page }) => {
  await addAccount(page, "River Bank", "150000");
  await page.reload();
  await expect(account(page, "River Bank")).toContainText("150.000");
  // What needs a server is not offered.
  await expect(page.getByRole("link", { name: "Banker" })).toHaveCount(0);
  await expect(page.getByRole("link", { name: "Importar" })).toHaveCount(0);
});

test("puts back a copy, also in another browser", async ({ page, browser }) => {
  await addAccount(page, "River Bank", "150000");
  const copy = await downloadCopy(page);
  expect(copy.subarray(0, 15).toString()).toBe("SQLite format 3");
  await addAccount(page, "Later Bank", "90000");
  await page.goto("/datos");
  await putBack(page, "keel.db", copy);
  await expect(page.getByText("Copia restaurada")).toBeVisible();
  await page.goto("/cuentas");
  await expect(account(page, "River Bank")).toBeVisible();
  await expect(account(page, "Later Bank")).toHaveCount(0);

  const other = await browser.newContext({ baseURL: "http://127.0.0.1:4790", locale: "es-CO", serviceWorkers: "block" });
  const there = await other.newPage();
  await there.goto("/datos");
  await putBack(there, "keel.db", copy);
  await expect(there.getByText("Copia restaurada")).toBeVisible();
  await there.goto("/cuentas");
  await expect(account(there, "River Bank")).toContainText("150.000");
  await other.close();
});

test("a file that is not a copy changes nothing", async ({ page }) => {
  await addAccount(page, "River Bank", "150000");
  const copy = await downloadCopy(page);
  const broken = Buffer.from(copy);
  broken.fill(0xff, 4096, 40_960);
  for (const file of [Buffer.from("not a copy"), copy.subarray(0, copy.length / 2), broken]) {
    await putBack(page, "strange.db", file);
    await expect(page.getByText("Ese archivo no es una copia de Keel").last()).toBeVisible();
    await expect(page.getByRole("button", { name: "Sí, reemplazar todo" })).toHaveCount(0);
  }
  await page.goto("/cuentas");
  await expect(account(page, "River Bank")).toContainText("150.000");
});

test("only one tab has it, and another one can take it", async ({ page, context }) => {
  await addAccount(page, "River Bank", "150000");
  const second = await context.newPage();
  await second.goto("/cuentas");
  await expect(second.getByText("Keel está abierto en otra pestaña.")).toBeVisible();
  await second.getByRole("button", { name: "Usar aquí" }).click();
  await expect(account(second, "River Bank")).toBeVisible();
  await expect(page.getByText("Keel está abierto en otra pestaña.")).toBeVisible();
  await addAccount(second, "Later Bank", "90000");
  await page.getByRole("button", { name: "Usar aquí" }).click();
  await expect(account(page, "Later Bank")).toBeVisible();
});

test("saves the transactions as a file", async ({ page }) => {
  await addAccount(page, "River Bank", "150000");
  await page.goto("/datos");
  const [file] = await Promise.all([page.waitForEvent("download"), page.getByRole("link", { name: "Exportar movimientos" }).click()]);
  expect(file.suggestedFilename()).toMatch(/\.csv$/);
  expect(readFileSync(await file.path(), "utf8")).toContain("River Bank");
});
