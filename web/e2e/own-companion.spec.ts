import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";
import { addPerson, put } from "./data.ts";
import { plugin, plum } from "./files.ts";

const SPANISH = { name: "Ciruela", description: "Dragón", companion: { frames: ["walk0", "walk1", "sit0", "sleep0"], says: ["Grrr"], pace: "runs", gives: "fire" } };
const UNLOCKED = { eggs: { theme: "5" }, banker: { theme: "calico", name: "Nube" } };
const choose = (page: Page, buffer: Buffer) => page.getByLabel("Archivo de la mascota").setInputFiles({ name: "plum.keel", mimeType: "application/octet-stream", buffer });
const accessible = async (page: Page) => expect((await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"]).analyze()).violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`)).toEqual([]);
/** How many different colors are seen: none in an empty one. */
const colorsOf = (page: Page, canvas: string) =>
  page.locator(canvas).evaluate((c: HTMLCanvasElement) => {
    const { data } = c.getContext("2d")!.getImageData(0, 0, c.width, c.height);
    const seen = new Set<string>();
    for (let i = 0; i < data.length; i += 4) if (data[i + 3]) seen.add(`#${[...data.slice(i, i + 3)].map((v) => v.toString(16).padStart(2, "0")).join("")}`);
    return [...seen];
  });

test("one brings theirs, sees it walk, keeps it and takes it away", async ({ page: admin, browser, playwright, baseURL }, info) => {
  const { api } = await addPerson(admin.request, playwright, baseURL!);
  const wear = (pieces: Record<string, object>) => put(api, "/look", { changes: Object.entries(pieces).map(([key, value]) => ({ key, value, ago: 0 })) });
  await wear(UNLOCKED);
  const { cookies } = await api.storageState();
  const context = await browser.newContext({ baseURL: baseURL!, viewport: admin.viewportSize(), storageState: { cookies, origins: [] } });
  const page = await context.newPage();
  const theme = async () => ((await (await api.get("/api/look")).json()) as { pieces: Record<string, { theme: string; name?: string }> }).pieces.banker;

  await page.goto("/asistente");
  // The plugin of a bank is not a companion.
  await choose(page, plugin());
  await expect(page.getByRole("alert").getByText("Ese archivo no es una mascota.")).toBeVisible();

  await choose(page, plum(SPANISH));
  const sheet = page.getByRole("dialog", { name: "Agregar mascota" });
  await expect(sheet.getByText("Dragón. Contesta «Grrr» y suelta fuego.")).toBeVisible();
  await expect(sheet.getByRole("listitem")).toHaveText(["Camina 1", "Camina 2", "Sentada", "Dormida"]);
  await expect.poll(async () => (await colorsOf(page, ".companion-stroll canvas")).length).toBeGreaterThan(4);
  const canvas = sheet.locator(".companion-stroll canvas");
  const before = await canvas.boundingBox();
  await expect.poll(async () => (await canvas.boundingBox())!.x).not.toBe(before!.x);
  await accessible(page);
  await page.waitForFunction(() => document.getAnimations().every((a) => a.playState !== "running"));
  await page.screenshot({ path: `screenshots/${info.project.name}-own-companion-preview.png` });
  // Nothing is kept until they say so.
  expect(await (await api.get("/api/companions")).json()).toEqual([]);
  await sheet.getByRole("button", { name: "Agregar", exact: true }).click();
  await expect(sheet).toHaveCount(0);
  await expect.poll(theme).toEqual({ theme: "own-plum", name: "Nube" });
  await expect(page.getByRole("radio", { name: "Ciruela" })).toBeChecked();
  await expect.poll(async () => (await colorsOf(page, ".companion canvas")).length).toBeGreaterThan(4);
  await page.waitForTimeout(400);
  await accessible(page);
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
  await page.screenshot({ path: `screenshots/${info.project.name}-own-companion-settings.png`, fullPage: true });

  // Touched, it says what its card says.
  await page.goto("/cuentas");
  await expect.poll(async () => (await colorsOf(page, ".companion canvas")).length).toBeGreaterThan(4);
  expect(await colorsOf(page, ".companion canvas")).not.toContain("#efe9da");
  const box = (await page.locator(".companion canvas").boundingBox())!;
  await page.mouse.click(box.x + 32, box.y + 26);
  await expect(page.locator(".companion .says")).toHaveText("Grrr");
  await page.screenshot({ path: `screenshots/${info.project.name}-own-companion.png` });

  // On a dark page Keel gives it an edge, and it is there without a connection.
  await page.emulateMedia({ colorScheme: "dark" });
  await expect.poll(async () => colorsOf(page, ".companion canvas")).toContain("#efe9da");
  await page.route("**/api/**", (r) => r.abort());
  await page.reload();
  await expect.poll(async () => colorsOf(page, ".companion canvas")).toContain("#efe9da");
  await page.unroute("**/api/**");

  // Nobody else has it.
  await admin.goto("/");
  expect(await (await admin.request.get("/api/companions")).json()).toEqual([]);

  await page.goto("/asistente");
  await page.getByRole("button", { name: "Quitar Ciruela" }).click();
  await page.getByRole("button", { name: "Sí, quitar Ciruela" }).click();
  await expect(page.getByRole("radio", { name: "Ninguna" })).toBeChecked();
  await expect(page.getByRole("radio", { name: "Ciruela" })).toHaveCount(0);
  await expect(page.locator(".companion canvas")).toHaveCount(0);
  await context.close();
});

test("where plugins are installed, a companion is not spoken of", async ({ page }) => {
  await page.goto("/plugins");
  await page.getByLabel("Archivo del plugin").setInputFiles({ name: "plum.keel", mimeType: "application/octet-stream", buffer: plum() });
  await expect(page.getByRole("alert").getByText("Ese archivo no es de un banco ni de inversiones.")).toBeVisible();
});
