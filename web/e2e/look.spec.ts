import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Browser, type Page } from "@playwright/test";
import { addPerson, PASSWORD, unique } from "./data.ts";

/** All of them say whose they are: this is the one with that name. */
const KEEL = /RegistrarKeel/;
const NOBODY = { cookies: [], origins: [] };

/** A browser of its own, as another device, with someone in. */
async function device(browser: Browser, baseURL: string, name: string) {
  const context = await browser.newContext({ baseURL, storageState: NOBODY });
  const page = await context.newPage();
  await page.goto("/apariencia");
  await enter(page, name);
  await expect(page.getByRole("heading", { name: "Tema", exact: true })).toBeVisible();
  return page;
}

async function enter(page: Page, name: string) {
  const field = page.getByLabel("Contraseña", { exact: true });
  await field.waitFor();
  await page.getByLabel("Usuario").fill(name);
  await field.fill(PASSWORD);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(page.locator(".shell")).toBeVisible();
}

const accent = (page: Page) => page.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue("--accent"));
const theme = (page: Page, name: RegExp) => page.locator(".look").filter({ hasText: name });
const sync = (page: Page) => page.getByLabel("Usar el mismo tema en todos mis dispositivos");
/** As when the person goes back to the tab. */
const comeBack = (page: Page) => page.evaluate(() => document.dispatchEvent(new Event("visibilitychange")));

async function pick(page: Page, look: RegExp, part: string, color: string) {
  await theme(page, look).click();
  // The input is not seen: what is touched is the circle.
  await page.getByRole("dialog").getByRole("group", { name: new RegExp(`^${part}`) }).locator("label").filter({ hasText: color }).click();
}

test("changes the colors of a theme, tried before it is used, on all the devices", async ({ page, browser, playwright, baseURL }) => {
  const person = await addPerson(page.request, playwright, baseURL!);
  const one = await device(browser, baseURL!, person.name);
  const two = await device(browser, baseURL!, person.name);
  const before = await accent(one);

  await pick(one, KEEL, "Acento", "Petróleo");
  await expect(one.getByRole("dialog").getByText("Petróleo", { exact: true }).first()).toBeVisible();
  // Only the small screens change, and closing leaves everything as it was.
  expect(await accent(one)).toBe(before);
  await one.getByRole("button", { name: "Cerrar" }).click();
  await expect(one.getByRole("dialog")).toHaveCount(0);
  expect(await accent(one)).toBe(before);

  await pick(one, KEEL, "Acento", "Petróleo");
  await one.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect.poll(() => accent(one)).toContain("#0f5f6e");
  await expect.poll(async () => (await comeBack(two), accent(two))).toContain("#0f5f6e");
  // Also right after opening, before Keel answers.
  await two.route("**/api/look", (r) => r.abort());
  await two.reload();
  expect(await accent(two)).toContain("#0f5f6e");
});

test("each theme also changes the shapes, the charts and the figures, on all the devices", async ({ page, browser, playwright, baseURL }) => {
  const person = await addPerson(page.request, playwright, baseURL!);
  const one = await device(browser, baseURL!, person.name);
  const two = await device(browser, baseURL!, person.name);
  // Without the marks of having just been opened, which go away.
  const worn = (p: Page) => p.evaluate(() => { const { opening: _, greeting: __, ...rest } = document.documentElement.dataset; return rest; });
  const use = async (name: RegExp) => {
    await theme(one, name).click();
    await one.getByRole("button", { name: "Usar este tema", exact: true }).click();
    await expect(one.getByRole("dialog")).toHaveCount(0);
  };
  const keel = await worn(one);
  await use(/Pastel/);
  await expect.poll(() => worn(one)).toMatchObject({ look: "pastel", cards: "soft", chart: "round", feel: "bouncy" });
  await use(/Puntos/);
  await expect.poll(() => worn(one)).toMatchObject({ look: "dots", cards: "line", chart: "dots", feel: "dry" });
  await expect.poll(async () => (await comeBack(two), (await worn(two)).look)).toBe("dots");
  await use(/Neón/);
  await expect.poll(() => worn(one)).toMatchObject({ look: "neon", cards: "lit", chart: "lit", feel: "spark" });
  // The glass is only solid for whoever asks for it.
  await use(/Cristal/);
  await expect.poll(() => worn(one)).toMatchObject({ look: "glass", cards: "glass", chart: "glass", feel: "smooth" });
  const blur = () => one.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue("--behind").trim());
  expect(await blur()).toContain("blur");
  const session = await one.context().newCDPSession(one);
  await session.send("Emulation.setEmulatedMedia", { features: [{ name: "prefers-reduced-transparency", value: "reduce" }] });
  expect(await blur()).toBe("none");
  await session.send("Emulation.setEmulatedMedia", { features: [] });
  await use(/Puntos/);
  // The small font arrives: without it, the figures would not be in dots.
  await one.goto("/");
  await expect.poll(() => one.evaluate(async () => (await document.fonts.load('900 40px "Keel Dots"', "123")).length)).toBe(1);
  // With their own color, and back to the first one, nothing is left of it.
  await one.goto("/apariencia");
  await pick(one, /Puntos/, "Acento", "Petróleo");
  await one.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect.poll(() => accent(one)).toContain("#0f5f6e");
  await use(KEEL);
  await expect.poll(() => worn(one)).toEqual(keel);
});

test("saves a theme of their own with any color, renames it and removes it", async ({ page, browser, playwright, baseURL }) => {
  const person = await addPerson(page.request, playwright, baseURL!);
  const one = await device(browser, baseURL!, person.name);
  await pick(one, KEEL, "Acento", "Otro color");
  const sheet = one.getByRole("dialog");
  await sheet.getByLabel("Código de acento").fill("#ffe600");
  await one.emulateMedia({ colorScheme: "light" });
  await expect(sheet.getByText("Lo ajustamos para que se lea bien en modo claro.")).toBeVisible();
  await one.emulateMedia({ colorScheme: "dark" });
  await expect(sheet.getByText(/^Lo ajustamos/)).toHaveCount(0);
  await one.emulateMedia({ colorScheme: "light" });
  // The keyboard also moves them.
  const hue = sheet.getByLabel("Tono de acento");
  const at = await hue.inputValue();
  await hue.press("ArrowRight");
  expect(Number(await hue.inputValue())).toBeGreaterThan(Number(at));
  await sheet.getByLabel("Código de acento").fill("#d01c1c");
  await expect(sheet.getByText(/Se parece al rojo de las alertas/)).toBeVisible();
  await sheet.getByLabel("Código de acento").fill("#7a1fa2");
  await sheet.getByRole("button", { name: "Guardar como tema mío" }).click();
  await sheet.getByLabel("Nombre del tema").fill("Mi morado");
  await sheet.getByRole("button", { name: "Guardar y usar" }).click();
  await expect(theme(one, /Mi morado/)).toHaveAttribute("aria-current", "true");
  await expect.poll(() => accent(one)).toContain("#7a1fa2");
  // The one of Keel stays as it was.
  await theme(one, KEEL).click();
  await expect(sheet.getByRole("button", { name: "Restablecer" })).toHaveCount(0);
  await sheet.getByRole("button", { name: "Usar este tema" }).click();
  await expect.poll(() => accent(one)).not.toContain("#7a1fa2");

  await theme(one, /Mi morado/).click();
  await sheet.getByLabel("Nombre", { exact: true }).fill("Uva");
  await sheet.getByRole("button", { name: "Usar este tema" }).click();
  await expect(theme(one, /Uva/)).toHaveAttribute("aria-current", "true");
  const two = await device(browser, baseURL!, person.name);
  await expect(theme(two, /Uva/)).toHaveAttribute("aria-current", "true");

  await theme(one, /Uva/).click();
  await sheet.getByRole("button", { name: "Eliminar" }).click();
  await expect(theme(one, /Uva/)).toHaveCount(0);
  await one.getByRole("button", { name: "Deshacer" }).click();
  await expect(theme(one, /Uva/)).toHaveAttribute("aria-current", "true");
  await theme(one, /Uva/).click();
  await sheet.getByRole("button", { name: "Eliminar" }).click();
  await expect(theme(one, KEEL)).toHaveAttribute("aria-current", "true");
  await expect(async () => {
    await comeBack(two);
    await expect(theme(two, /Uva/)).toHaveCount(0, { timeout: 500 });
  }).toPass();
});

test("without a connection it changes at once, and it is sent later", async ({ page, browser, playwright, baseURL }) => {
  const person = await addPerson(page.request, playwright, baseURL!);
  const one = await device(browser, baseURL!, person.name);
  await one.context().setOffline(true);
  await pick(one, KEEL, "Fondo", "Arena");
  await one.getByRole("button", { name: "Guardar", exact: true }).click();
  const paper = () => one.evaluate(() => getComputedStyle(document.documentElement).backgroundColor);
  await expect.poll(paper).toBe("rgb(245, 239, 228)");
  // While it waits, something older arrives from another device.
  await person.api.put("/api/look", { data: { changes: [{ key: "keel", value: { theme: "keel", paper: "rose" }, ago: 3_600_000 }] } });
  await one.context().setOffline(false);
  await expect.poll(async () => (await (await person.api.get("/api/look")).json()).pieces.keel?.paper, { timeout: 25_000 }).toBe("sand");
  expect(await paper()).toBe("rgb(245, 239, 228)");
});

test("a device may have its own, and the most recent change wins when it follows the others again", async ({ page, browser, playwright, baseURL }) => {
  const person = await addPerson(page.request, playwright, baseURL!);
  const one = await device(browser, baseURL!, person.name);
  const two = await device(browser, baseURL!, person.name);
  await expect(sync(two)).toBeChecked();
  await sync(two).uncheck();
  await pick(two, KEEL, "Acento", "Ciruela");
  await two.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect.poll(() => accent(two)).toContain("#86306f");
  await pick(one, KEEL, "Acento", "Azul");
  await one.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect.poll(async () => (await (await person.api.get("/api/look")).json()).pieces.keel?.accent).toBe("blue");
  await two.reload();
  await expect(sync(two)).not.toBeChecked();
  await comeBack(two);
  await two.waitForTimeout(500);
  expect(await accent(two)).toContain("#86306f");
  expect(await accent(one)).toContain("#1f5a96");
  await sync(two).check();
  await expect.poll(() => accent(two)).toContain("#1f5a96");
});

test("two people on the same browser keep each one their own", async ({ page, browser, playwright, baseURL }) => {
  const first = await addPerson(page.request, playwright, baseURL!);
  const second = await addPerson(page.request, playwright, baseURL!);
  const p = await device(browser, baseURL!, first.name);
  await pick(p, KEEL, "Acento", "Ciruela");
  await p.getByRole("button", { name: "Guardar como tema mío" }).click();
  const name = `Secreto ${unique()}`;
  await p.getByLabel("Nombre del tema").fill(name);
  await p.getByRole("button", { name: "Guardar y usar" }).click();
  await expect.poll(() => accent(p)).toContain("#86306f");
  const leave = async () => {
    await p.goto("/mi-cuenta");
    await p.getByRole("button", { name: "Cerrar sesión" }).click();
    await p.getByLabel("Contraseña", { exact: true }).waitFor();
  };
  await leave();
  // The last one seen, without saying whose it is.
  expect(await accent(p)).toContain("#86306f");
  await expect(p.getByText(name)).toHaveCount(0);

  await enter(p, second.name);
  await p.goto("/apariencia");
  await expect(theme(p, KEEL)).toHaveAttribute("aria-current", "true");
  await expect(p.getByText(name)).toHaveCount(0);
  expect(await accent(p)).toContain("#3a3ca6");
  await pick(p, KEEL, "Acento", "Azul");
  await p.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect.poll(() => accent(p)).toContain("#1f5a96");

  await leave();
  await enter(p, first.name);
  await p.goto("/apariencia");
  await expect(theme(p, new RegExp(name))).toHaveAttribute("aria-current", "true");
  expect(await accent(p)).toContain("#86306f");
});

for (const mode of ["light", "dark"] as const) {
  test(`the editor in ${mode} mode: accessible and without overflow`, async ({ page, browser, playwright, baseURL }, info) => {
    const person = await addPerson(page.request, playwright, baseURL!);
    const p = await device(browser, baseURL!, person.name);
    await p.evaluate((m) => localStorage.setItem("keel-theme", m), mode);
    await p.reload();
    const check = async (name: string) => {
      await p.waitForTimeout(450);
      await p.screenshot({ path: `screenshots/${info.project.name}-${mode}-look-${name}.png` });
      expect(await p.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
      const r = await new AxeBuilder({ page: p }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"]).analyze();
      expect(r.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`), name).toEqual([]);
    };
    const changes = [
      { key: "a1", value: { theme: "keel", name: "Uva", accent: "#7a1fa2", paper: "rose", chart: "plum" }, ago: 0 },
      { key: "a2", value: { theme: "keel", name: "Noche en el mar con un nombre muy largo", accent: "teal", paper: "mist", chart: "blue" }, ago: 0 },
      { key: "a3", value: { theme: "keel", name: "Negro", accent: "#ffb000", paper: "#000000", chart: "copper" }, ago: 0 },
    ];
    expect((await person.api.put("/api/look", { data: { changes } })).ok()).toBe(true);
    await p.reload();
    await expect(theme(p, /Uva/)).toBeVisible();
    await check("gallery");
    await theme(p, /Negro/).click();
    await expect(p.getByLabel("Tono de acento")).toBeVisible();
    await check("editor");
    await p.getByRole("button", { name: "Usar este tema" }).click();
    await expect(theme(p, /Negro/)).toHaveAttribute("aria-current", "true");
    for (const [path, name] of [["/", "dashboard"], ["/movimientos", "transactions"], ["/ajustes", "settings"]] as const) {
      await p.goto(path);
      await expect(p.getByRole("button", { name: /^Registrar/ }).first()).toBeVisible();
      await check(name);
    }
  });
}
