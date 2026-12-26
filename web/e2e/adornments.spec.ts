import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Browser, type Page } from "@playwright/test";
import { SCENE_HAS, type SceneId } from "../src/features/appearance/model/themes.ts";
import { addPerson, PASSWORD, unique } from "./data.ts";

const DAY: Record<SceneId, string> = {
  winter: "2027-01-15", spring: "2027-04-15", summer: "2027-07-15", autumn: "2026-10-10",
  love: "2026-09-19", halloween: "2026-10-31", candles: "2026-12-07", christmas: "2026-12-24", fireworks: "2026-12-31",
};
const SCENES = Object.keys(DAY) as SceneId[];
/** The time goes on: only the day is another one. */
const setDay = (page: Page, scene: SceneId) => page.clock.setSystemTime(new Date(`${DAY[scene]}T15:00:00-05:00`));
const at = (scene: SceneId) => `:root[data-scene="${scene}"]`;

async function look(page: Page, theme: string, adorned = false) {
  const changes = [{ key: "active", value: { theme }, ago: 0 }, { key: "adornments", value: adorned ? { theme: "on" } : null, ago: 0 }];
  expect((await page.request.put("/api/look", { data: { changes } })).ok()).toBe(true);
}

/** Nothing that is drawn with strong colors is under something to be read. */
const covered = (page: Page) =>
  page.evaluate(() => {
    const boxes = [...document.querySelectorAll(".ground > svg, .corner, .edge > svg")].map((e) => e.getBoundingClientRect()).filter((r) => r.width);
    const walker = document.createTreeWalker(document.querySelector("main")!, NodeFilter.SHOW_TEXT);
    const found: string[] = [];
    for (let n = walker.nextNode(); n; n = walker.nextNode()) {
      if (!n.textContent!.trim() || !n.parentElement!.checkVisibility() || n.parentElement!.closest(".sr-only")) continue;
      const range = document.createRange();
      range.selectNodeContents(n);
      const r = range.getBoundingClientRect();
      // A line is taller than its letters.
      if (r.width > 1 && boxes.some((b) => r.left < b.right - 2 && r.right > b.left + 2 && r.top + 6 < b.bottom && r.bottom - 6 > b.top)) found.push(n.textContent!.trim());
    }
    return found;
  });

for (const scene of SCENES)
  test(`${scene}: everything is read, with its adornments behind`, async ({ page }, info) => {
    await setDay(page, scene);
    await look(page, "seasons");
    await page.goto("/");
    await expect(page.locator(`${at(scene)}[data-look="seasons"]`)).toBeAttached();
    for (const mode of ["light", "dark"] as const) {
      await page.evaluate((m) => localStorage.setItem("keel-theme", m), mode);
      for (const [path, name, text] of [["/", "dashboard", "Tengo en cuentas"], ["/cuentas", "accounts", "North Bank"], ["/ajustes", "settings", "Apariencia"]] as const) {
        await page.goto(path);
        await expect(page.getByText(text).first()).toBeVisible();
        await expect(page.locator(".falling")).toBeAttached();
        for (const part of SCENE_HAS[scene].split(" ").filter((p) => p && (p !== "corner" || path === "/"))) await expect(page.locator(`.${part}`).first()).toBeAttached();
        await page.waitForTimeout(scene === "fireworks" ? 2_600 : 350);
        await page.screenshot({ path: `screenshots/scenes/${info.project.name}-${mode}-${scene}-${name}.png` });
        expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth), `${name} overflows`).toBe(0);
        expect(await covered(page), name).toEqual([]);
        const r = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"]).analyze();
        expect(r.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`), name).toEqual([]);
        await page.evaluate(() => scrollTo(0, document.documentElement.scrollHeight));
        expect(await covered(page), `the end of ${name}`).toEqual([]);
        if (path === "/") await page.screenshot({ path: `screenshots/scenes/${info.project.name}-${mode}-${scene}-end.png` });
      }
    }
  });

test("the adornments go over any theme, with its colors", async ({ page }, info) => {
  await setDay(page, "christmas");
  for (const theme of ["keel", "pastel", "dots", "neon", "glass"]) {
    await look(page, theme, true);
    await page.goto("/");
    await expect(page.locator(`${at("christmas")}[data-look="${theme}"]`)).toBeAttached();
    for (const mode of ["light", "dark"] as const) {
      await page.evaluate((m) => localStorage.setItem("keel-theme", m), mode);
      await page.goto("/");
      await expect(page.locator(".edge")).toBeAttached();
      await page.waitForTimeout(900);
      await page.screenshot({ path: `screenshots/scenes/${info.project.name}-${mode}-over-${theme}.png` });
      expect(await covered(page), theme).toEqual([]);
    }
  }
});

test("the small screen of the theme has the colors of its adornments", async ({ page }) => {
  await setDay(page, "christmas");
  await look(page, "keel");
  await page.goto("/apariencia");
  const lights = page.locator('.mini[data-look="seasons"] .mini-adornments path');
  await expect(lights.first()).toBeAttached();
  const styles = await lights.evaluateAll((all) => all.map((p) => { const { fill, stroke } = getComputedStyle(p); return { own: p.getAttribute("stroke") !== null, fill, stroke }; }));
  expect(styles.filter((s) => !s.own && s.stroke !== "none")).toEqual([]);
  expect(new Set(styles.map((s) => s.fill)).size).toBeGreaterThan(4);
});

test("without adornments nothing of them is there", async ({ page }) => {
  await setDay(page, "christmas");
  await look(page, "keel");
  await page.goto("/");
  await expect(page.getByText("Tengo en cuentas")).toBeVisible();
  await page.waitForLoadState("networkidle");
  await expect(page.locator(".falling, .adornment, .corner")).toHaveCount(0);
  expect(await page.locator(":root").getAttribute("data-scene")).toBeNull();
});

async function device(browser: Browser, baseURL: string, name: string) {
  const context = await browser.newContext({ baseURL, storageState: { cookies: [], origins: [] } });
  const page = await context.newPage();
  await setDay(page, "halloween");
  await page.goto("/apariencia");
  await page.getByLabel("Usuario").fill(name);
  await page.getByLabel("Contraseña", { exact: true }).fill(PASSWORD);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Tema", exact: true })).toBeVisible();
  return page;
}
const comeBack = (page: Page) => page.evaluate(() => document.dispatchEvent(new Event("visibilitychange")));

test("the adornments follow the person, and the effects stay in the device", async ({ page, browser, playwright, baseURL }) => {
  const person = await addPerson(page.request, playwright, baseURL!);
  const other = await addPerson(page.request, playwright, baseURL!);
  const one = await device(browser, baseURL!, person.name);
  const two = await device(browser, baseURL!, person.name);
  const theirs = await device(browser, baseURL!, other.name);
  const adorned = "Adornos de temporada en cualquier tema";
  await expect(one.getByLabel(adorned)).not.toBeChecked();
  await expect(one.getByText("Ahora, Halloween.")).toBeVisible();
  await one.getByLabel(adorned).check();
  await expect(one.locator(at("halloween"))).toBeAttached();
  await expect(one.locator(".falling")).toBeAttached();
  await expect.poll(async () => (await comeBack(two), two.getByLabel(adorned).isChecked())).toBe(true);
  await expect(two.locator(".falling")).toBeAttached();

  await one.getByLabel("Efectos en movimiento").uncheck();
  await expect(one.locator(".falling")).toHaveCount(0);
  // What is drawn stays, still.
  await expect(one.locator(".ground")).toBeAttached();
  await one.reload();
  await expect(one.locator(".ground")).toBeAttached();
  await expect(one.locator(".falling")).toHaveCount(0);
  await comeBack(two);
  await expect(two.locator(".falling")).toBeAttached();

  await two.getByLabel(adorned).uncheck();
  await expect(two.locator(".falling, .ground")).toHaveCount(0);
  await expect.poll(async () => (await comeBack(one), one.locator(".ground").count())).toBe(0);
  await comeBack(theirs);
  await expect(theirs.getByLabel(adorned)).not.toBeChecked();
});

test("nothing moves for whoever asked for less motion, nor out of sight", async ({ page }) => {
  await setDay(page, "winter");
  await look(page, "seasons");
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/apariencia");
  await expect(page.locator(".floor")).toBeAttached();
  await expect(page.locator(".falling")).toHaveCount(0);
  await expect(page.getByLabel("Efectos en movimiento")).toBeDisabled();
  await page.emulateMedia({ reducedMotion: "no-preference" });
  await expect(page.locator(".falling")).toBeAttached();

  const picture = () => page.evaluate(() => document.querySelector<HTMLCanvasElement>(".falling")!.toDataURL());
  const hide = (hidden: boolean) =>
    page.evaluate((h) => {
      Object.defineProperty(document, "hidden", { configurable: true, get: () => h });
      document.dispatchEvent(new Event("visibilitychange"));
    }, hidden);
  const first = await picture();
  await expect.poll(picture).not.toBe(first);
  await hide(true);
  const stopped = await picture();
  await page.waitForTimeout(300);
  expect(await picture()).toBe(stopped);
  await hide(false);
  await expect.poll(picture).not.toBe(stopped);
});

test("the one of the seasons changes by itself when the date does, also with colors of the person", async ({ page }) => {
  await setDay(page, "autumn");
  const key = `look-${unique()}`;
  const changes = [{ key, value: { theme: "seasons", name: "Mi campo", accent: "blue" }, ago: 0 }, { key: "active", value: { theme: key }, ago: 0 }, { key: "adornments", value: null, ago: 0 }];
  const r = await page.request.put("/api/look", { data: { changes } });
  expect(r.ok(), await r.text()).toBe(true);
  await page.goto("/apariencia");
  await expect(page.locator(at("autumn"))).toBeAttached();
  const value = (name: string) => page.evaluate((n) => getComputedStyle(document.documentElement).getPropertyValue(n), name);
  const [paper, accent] = [await value("--paper"), await value("--accent")];
  await setDay(page, "christmas");
  await comeBack(page);
  await expect(page.locator(`${at("christmas")}[data-season="winter"]`)).toBeAttached();
  expect(await value("--paper")).not.toBe(paper);
  expect(accent).toContain("#");
  await page.locator(".look").filter({ hasText: "Estaciones" }).last().click();
  await expect(page.getByRole("dialog").getByText("ahora es Navidad")).toBeVisible();
  await page.request.put("/api/look", { data: { changes: [{ key, value: null, ago: 0 }, { key: "active", value: { theme: "keel" }, ago: 0 }] } });
});
