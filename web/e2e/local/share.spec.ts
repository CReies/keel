import { type Browser, expect, type Page, test } from "@playwright/test";
import { Google } from "./google.ts";

const PHRASE = "tres gatos en el balcón";

async function addAccount(page: Page, name: string) {
  await page.goto("/cuentas");
  await page.getByRole("button", { name: "Agregar cuenta" }).click();
  await page.getByLabel("Nombre").fill(name);
  await page.getByLabel("Saldo inicial").fill("150000");
  await page.getByRole("button", { name: "Guardar cuenta" }).click();
  await expect(page.getByText("Cuenta guardada")).toBeVisible();
}

const account = (page: Page, name: string) => page.locator("main").getByRole("link", { name: new RegExp(name) });
/** Without loading the page again: the permission of Google lives in it. */
const go = (page: Page, path: string) => page.evaluate((p) => {
  history.pushState(null, "", p);
  dispatchEvent(new PopStateEvent("popstate"));
}, path);

async function device(browser: Browser, google: Google) {
  const context = await browser.newContext({ baseURL: "http://127.0.0.1:4790", locale: "es-CO", timezoneId: "America/Bogota", serviceWorkers: "block" });
  await google.reach(context);
  const page = await context.newPage();
  page.on("pageerror", (e) => expect.soft(e.message).toBe(""));
  return page;
}

/** The recovery code. */
async function begin(page: Page) {
  await page.goto("/datos");
  await page.getByRole("button", { name: "Conectar Google Drive" }).click();
  await page.getByLabel("Frase", { exact: true }).fill(PHRASE);
  await page.getByLabel("Repite la frase").fill(PHRASE);
  await page.getByRole("button", { name: "Continuar" }).click();
  const code = await page.locator("code").innerText();
  await page.getByLabel("Ya guardé el código").check();
  await page.getByRole("button", { name: "Empezar a sincronizar" }).click();
  await expect(page.getByText("Guardado en Drive")).toBeVisible();
  return code;
}

test("two browsers end up with the same, and Drive cannot read it", async ({ browser }) => {
  const google = new Google();
  const [phone, laptop] = [await device(browser, google), await device(browser, google)];
  await addAccount(phone, "River Bank");
  await phone.goto("/datos");
  // Nothing goes out before the person has the code.
  expect(google.files).toHaveLength(0);
  await begin(phone);

  await addAccount(laptop, "Old Bank");
  await laptop.goto("/datos");
  await laptop.getByRole("button", { name: "Conectar Google Drive" }).click();
  await laptop.getByLabel("Frase").fill("tres gatos en el tejado");
  await laptop.getByRole("button", { name: "Abrir mis datos" }).click();
  await expect(laptop.getByText("No abre con eso")).toBeVisible();
  await laptop.getByLabel("Frase").fill(PHRASE);
  await laptop.getByRole("button", { name: "Abrir mis datos" }).click();
  await expect(laptop.getByText("Guardado en Drive")).toBeVisible();
  await go(laptop, "/cuentas");
  await expect(account(laptop, "River Bank")).toContainText("150.000");
  await expect(account(laptop, "Old Bank")).toHaveCount(0);

  // It goes up by itself, and the other one brings it when it is asked.
  await laptop.getByRole("button", { name: "Agregar cuenta" }).click();
  await laptop.getByLabel("Nombre").fill("Cash box");
  await laptop.getByLabel("Saldo inicial").fill("20000");
  const files = google.files.length;
  await laptop.getByRole("button", { name: "Guardar cuenta" }).click();
  await expect.poll(() => google.files.length, { timeout: 15_000 }).toBeGreaterThan(files);
  await phone.getByRole("button", { name: "Sincronizar ahora" }).click();
  await go(phone, "/cuentas");
  await expect(account(phone, "Cash box")).toContainText("20.000");

  const all = Buffer.concat(google.files.map((f) => f.bytes)).toString("latin1");
  for (const secret of ["River Bank", "Cash box", "SQLite", "gatos"]) expect(all).not.toContain(secret);
});

test("the recovery code opens it, and the hour of Google ending loses nothing", async ({ browser }) => {
  const google = new Google();
  const [phone, laptop] = [await device(browser, google), await device(browser, google)];
  await addAccount(phone, "River Bank");
  const code = await begin(phone);

  await laptop.goto("/datos");
  await laptop.getByRole("button", { name: "Conectar Google Drive" }).click();
  await laptop.getByRole("button", { name: "Olvidé la frase" }).click();
  await laptop.getByLabel("Código de recuperación").fill(code.toLowerCase());
  await laptop.getByRole("button", { name: "Abrir mis datos" }).click();
  await expect(laptop.getByText("Guardado en Drive")).toBeVisible();

  google.answers = 401;
  await phone.getByRole("button", { name: "Sincronizar ahora" }).click();
  await expect(phone.getByText("Google pide entrar de nuevo")).toBeVisible();
  await go(phone, "/cuentas");
  await expect(account(phone, "River Bank")).toBeVisible();
  google.answers = undefined;
  // As when opening Keel another day.
  await phone.goto("/datos");
  await phone.getByRole("button", { name: "Reconectar con Google" }).click();
  await expect(phone.getByText("Guardado en Drive")).toBeVisible();
});
