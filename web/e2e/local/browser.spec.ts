import { expect, type Page, test as base } from "@playwright/test";
import { readFileSync } from "node:fs";
import { open } from "./open.ts";

const test = base.extend({
  async context({ browser }, give) {
    const context = await open(browser);
    await give(context);
    await context.close();
  },
});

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
  await expect(page.getByRole("link", { name: "Plugins" })).toHaveCount(0);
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

  const other = await open(browser);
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

test("starts over, and the copy from before brings everything back", async ({ page }) => {
  await addAccount(page, "River Bank", "150000");
  await page.goto("/datos");
  await page.getByRole("button", { name: "Eliminar todo" }).click();
  await page.getByRole("button", { name: "Continuar" }).click();
  await page.getByRole("button", { name: "Sí, eliminar todo" }).click();
  await expect(page.getByText("Todo eliminado")).toBeVisible();
  await page.getByText("Si algo salió mal").click();
  const [file] = await Promise.all([page.waitForEvent("download"), page.getByRole("button", { name: "Descargar la copia anterior" }).click()]);
  const before = readFileSync(await file.path());
  await page.goto("/cuentas");
  await expect(page.getByText("Agrega tus bancos, billeteras y efectivo")).toBeVisible();
  await page.goto("/datos");
  await putBack(page, "before.db", before);
  await expect(page.getByText("Copia restaurada")).toBeVisible();
  await page.goto("/cuentas");
  await expect(account(page, "River Bank")).toContainText("150.000");
});

test("asks the browser to keep the data once there is some, and says so if it refuses", async ({ page }) => {
  await page.addInitScript(() => {
    const said = () => sessionStorage.getItem("said") ?? "";
    // In the prototype: WebKit gives another object each time.
    StorageManager.prototype.persisted = async () => said() === "yes";
    StorageManager.prototype.persist = async () => {
      sessionStorage.setItem("asked", `${Number(sessionStorage.getItem("asked")) + 1}`);
      return said() === "yes";
    };
  });
  const asked = () => page.evaluate(() => sessionStorage.getItem("asked"));
  await page.goto("/cuentas");
  await expect(page.getByText("o importa un archivo CSV o de Actual")).toBeVisible();
  expect(await asked()).toBeNull();
  await addAccount(page, "River Bank", "150000");
  expect(await asked()).toBe("1");
  await page.goto("/datos");
  const keep = page.getByRole("button", { name: "Pedirle que los conserve" });
  await keep.click();
  await expect(page.getByText("El navegador no lo prometió")).toBeVisible();
  await page.evaluate(() => sessionStorage.setItem("said", "yes"));
  await keep.click();
  await expect(keep).toHaveCount(0);
});
