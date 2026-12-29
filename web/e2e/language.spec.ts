import { expect, test, type Browser } from "@playwright/test";
import { addPerson, PASSWORD, unique } from "./data.ts";

/** A browser of its own, of someone who has never opened Keel. */
async function newcomer(browser: Browser, baseURL: string | undefined, locale: string) {
  const context = await browser.newContext({ baseURL: baseURL!, locale, storageState: { cookies: [], origins: [] } });
  return context.newPage();
}

test("Keel greets in the language of the device, and each person keeps theirs everywhere", async ({ page, browser, baseURL, playwright }) => {
  const name = `reader-${unique()}`;
  await addPerson(page.request, playwright, baseURL!, name);

  const first = await newcomer(browser, baseURL, "en-US");
  await first.goto("/ajustes");
  await expect(first.locator("html")).toHaveAttribute("lang", "en");
  await first.getByLabel("User", { exact: false }).first().fill(name);
  await first.getByLabel("Password", { exact: true }).fill(PASSWORD);
  await first.locator("form button.strong").click();
  await expect(first.getByRole("navigation", { name: "Settings" })).toBeVisible();
  await expect.poll(async () => (await (await first.request.get("/api/language")).json()).language).toBe("en");

  await first.goto("/mi-cuenta");
  await first.locator("select").first().selectOption("de");
  await expect(first.locator("html")).toHaveAttribute("lang", "de");
  await expect(first.getByRole("heading", { name: "Passwort" })).toBeVisible();

  // Another device, in another language, follows what was chosen.
  const second = await newcomer(browser, baseURL, "fr-FR");
  await second.goto("/ajustes");
  await expect(second.locator("html")).toHaveAttribute("lang", "fr");
  await second.locator("input[name=username]").fill(name);
  await second.locator("input[type=password]").fill(PASSWORD);
  await second.locator("form button.strong").click();
  await expect(second.locator("html")).toHaveAttribute("lang", "de");
});

test("whoever was here before there was a choice goes on in Spanish", async ({ page, context }) => {
  await context.addInitScript(() => Object.defineProperty(navigator, "languages", { value: ["en-US"] }));
  await page.goto("/ajustes");
  await expect(page.locator("html")).toHaveAttribute("lang", "es");
});

test("no page overflows with the longest words", async ({ page, browser, baseURL, playwright }) => {
  const name = `wide-${unique()}`;
  await addPerson(page.request, playwright, baseURL!, name);
  const theirs = await newcomer(browser, baseURL, "de-DE");
  await theirs.setViewportSize({ width: 360, height: 780 });
  await theirs.goto("/");
  await theirs.locator("input[name=username]").fill(name);
  await theirs.locator("input[type=password]").fill(PASSWORD);
  await theirs.locator("form button.strong").click();
  await expect(theirs.locator("main.login")).toHaveCount(0);
  for (const path of ["/", "/movimientos", "/cuentas", "/calendario", "/tarjetas", "/inversiones", "/prestamos", "/objetivos", "/presupuestos", "/ajustes", "/mi-cuenta", "/apariencia", "/datos", "/pais", "/asistente"]) {
    await theirs.goto(path);
    await expect(theirs.getByRole("heading").first()).toBeVisible();
    const over = await theirs.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(over, path).toBeLessThanOrEqual(0);
  }
});
