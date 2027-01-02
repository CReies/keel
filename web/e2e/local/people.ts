import { type Browser, expect, type Page } from "@playwright/test";
import type { Google } from "./google.ts";
import { open } from "./open.ts";

export const PHRASE = "tres gatos en el balcón";

export async function addAccount(page: Page, name: string) {
  await page.goto("/cuentas");
  await page.getByRole("button", { name: "Agregar cuenta" }).click();
  await page.getByLabel("Nombre").fill(name);
  await page.getByLabel("Saldo inicial").fill("150000");
  await page.getByRole("button", { name: "Guardar cuenta" }).click();
  await expect(page.getByText("Cuenta guardada")).toBeVisible();
}

/** Without loading the page again: the permission of Google lives in it. */
export const go = (page: Page, path: string) => page.evaluate((p) => {
  history.pushState(null, "", p);
  dispatchEvent(new PopStateEvent("popstate"));
}, path);

export async function device(browser: Browser, google: Google) {
  const context = await open(browser);
  await google.reach(context);
  const page = await context.newPage();
  page.on("pageerror", (e) => expect.soft(e.message).toBe(""));
  return page;
}

/** The recovery code. */
export async function begin(page: Page, from = "/datos") {
  await page.goto(from);
  await page.getByRole("button", { name: "Conectar Google Drive" }).click();
  await page.getByLabel("Frase", { exact: true }).fill(PHRASE);
  await page.getByLabel("Repite la frase").fill(PHRASE);
  await page.getByRole("button", { name: "Continuar" }).click();
  const code = await page.locator("code").innerText();
  await page.getByLabel("Ya guardé el código").check();
  await page.getByRole("button", { name: "Empezar a sincronizar" }).click();
  // The sheet closes when everything is up.
  await expect(page.getByRole("dialog")).toHaveCount(0);
  if (from === "/datos") await expect(page.getByText("Guardado en Drive")).toBeVisible();
  return code;
}

/** Enters with what another device already shares. */
export async function join(page: Page) {
  await page.goto("/datos");
  await page.getByRole("button", { name: "Conectar Google Drive" }).click();
  await page.getByLabel("Frase").fill(PHRASE);
  await page.getByRole("button", { name: "Abrir mis datos" }).click();
  await expect(page.getByText("Guardado en Drive")).toBeVisible();
}
