import { expect, test, type Browser, type Page } from "@playwright/test";
import { addPerson, PASSWORD, unique } from "./data.ts";

/** A browser of its own, of someone who has never opened Keel. */
async function newcomer(browser: Browser, baseURL: string | undefined, locale: string) {
  const context = await browser.newContext({ baseURL: baseURL!, locale, storageState: { cookies: [], origins: [] } });
  return context.newPage();
}

/** Without looking for any word: the page may be in any language. */
async function enter(page: Page, name: string) {
  await page.locator("input[name=username]").fill(name);
  await page.locator("input[type=password]").fill(PASSWORD);
  await page.locator("input[type=password]").press("Enter");
  await expect(page.locator("main.login")).toHaveCount(0);
}

test("Keel greets in the language of the device, and each person keeps theirs everywhere", async ({ page, browser, baseURL, playwright }) => {
  const name = `reader-${unique()}`;
  await addPerson(page.request, playwright, baseURL!, name);

  const first = await newcomer(browser, baseURL, "en-US");
  await first.goto("/ajustes");
  await expect(first.locator("html")).toHaveAttribute("lang", "en");
  await enter(first, name);
  await expect(first.getByRole("link", { name: /^Accounts/ }).first()).toBeVisible();
  await expect.poll(async () => (await (await first.request.get("/api/language")).json()).language).toBe("en");

  await first.goto("/mi-cuenta");
  await first.locator("select:has(option[lang=de])").selectOption("de");
  await expect(first.locator("html")).toHaveAttribute("lang", "de");
  await expect(first.getByRole("heading", { name: "Passwort" })).toBeVisible();

  // Another device, in another language, follows what was chosen.
  const second = await newcomer(browser, baseURL, "fr-FR");
  await second.goto("/ajustes");
  await expect(second.locator("html")).toHaveAttribute("lang", "fr");
  await enter(second, name);
  await expect(second.locator("html")).toHaveAttribute("lang", "de");
});

test("whoever was here before there was a choice goes on in Spanish", async ({ page, context }) => {
  await context.addInitScript(() => {
    localStorage.removeItem("keel-language");
    Object.defineProperty(navigator, "languages", { value: ["en-US"] });
  });
  await page.goto("/ajustes");
  await expect(page.locator("html")).toHaveAttribute("lang", "es");
});

test("no page overflows with the longest words", async ({ page, browser, baseURL, playwright }) => {
  const name = `wide-${unique()}`;
  await addPerson(page.request, playwright, baseURL!, name);
  const theirs = await newcomer(browser, baseURL, "de-DE");
  await theirs.setViewportSize({ width: 360, height: 780 });
  await theirs.goto("/");
  await enter(theirs, name);
  for (const path of ["/", "/movimientos", "/cuentas", "/calendario", "/tarjetas", "/inversiones", "/prestamos", "/objetivos", "/presupuestos", "/ajustes", "/mi-cuenta", "/apariencia", "/datos", "/pais", "/asistente"]) {
    await theirs.goto(path);
    await expect(theirs.getByRole("heading").first()).toBeVisible();
    const over = await theirs.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(over, path).toBeLessThanOrEqual(0);
  }
  // Nor while a section comes in from the side.
  await theirs.goto("/pais");
  await theirs.locator(".setting select").first().waitFor();
  const over = await theirs.evaluate(() => {
    const section = document.querySelector<HTMLElement>(".setting")!;
    section.style.animation = "none";
    void section.offsetWidth;
    section.style.animation = "";
    for (const a of section.getAnimations()) {
      a.pause();
      a.currentTime = 0;
    }
    return [section.getAnimations().length, document.documentElement.scrollWidth - document.documentElement.clientWidth];
  });
  expect(over).toEqual([1, 0]);
});
