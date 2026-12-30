import { expect, test, type Page } from "@playwright/test";
import { screensOn } from "../src/features/companion/model/hiding.ts";
import { today } from "../src/shared/lib/dates.ts";
import { accessible, at, isDrawn, noOverflow, pet, someone } from "./companion.ts";
import { put } from "./data.ts";

const egg = (page: Page) => page.getByRole("button", { name: "Huevo escondido" });

/** Goes around the screens until it is there, as whoever looks for it. */
async function lookFor(page: Page, found: number): Promise<string> {
  for (const path of screensOn(today(), found)) {
    await page.goto(path);
    if (await egg(page).waitFor({ timeout: 2_500 }).then(() => true, () => false)) return path;
  }
  throw new Error("There is no egg");
}
/** What it is over, if anything. */
const under = (page: Page) =>
  egg(page).evaluate((e) => {
    const r = e.getBoundingClientRect();
    const main = document.querySelector("main")!;
    const texts = document.createTreeWalker(main, NodeFilter.SHOW_TEXT);
    const hits: string[] = [];
    const touches = (b: DOMRect) => b.width > 0 && b.left < r.right && b.right > r.left && b.top < r.bottom && b.bottom > r.top;
    for (let n = texts.nextNode(); n; n = texts.nextNode()) {
      const range = document.createRange();
      range.selectNodeContents(n);
      if (n.textContent!.trim() && [...range.getClientRects()].some(touches)) hits.push(n.textContent!);
    }
    for (const x of main.querySelectorAll("a, button, input, select, svg, li, tr")) if (x !== e && touches(x.getBoundingClientRect())) hits.push(x.outerHTML.slice(0, 80));
    return hits;
  });

test("five eggs in empty places, and then who keeps the Banker company", async ({ page: admin, browser, playwright, baseURL }, info) => {
  test.setTimeout(120_000);
  const { page, look, another } = await someone(admin, browser, playwright, baseURL!);
  let before = "";
  for (let n = 1; n <= 5; n++) {
    const path = await lookFor(page, n - 1);
    expect(path).not.toBe(before);
    before = path;
    expect(await under(page)).toEqual([]);
    const box = (await egg(page).boundingBox())!;
    expect([box.width, box.height]).toEqual([44, 44]);
    await noOverflow(page);
    if (n === 1) await accessible(page);
    await page.screenshot({ path: `screenshots/${info.project.name}-egg-${n}.png` });
    await egg(page).click();
    // Only dots are seen.
    await expect(page.locator(".toast-dots .full")).toHaveCount(n);
    await expect(page.locator(".toast-dots i")).toHaveCount(5);
    await expect(page.locator(".toast").getByText(`${n} de 5`)).toHaveClass(/sr-only/);
    await expect(egg(page)).toHaveCount(0);
    if (n === 2) await page.screenshot({ path: `screenshots/${info.project.name}-egg-dots.png` });
    await expect.poll(async () => (await look()).eggs?.theme).toBe(String(n));
  }
  await expect(page.getByRole("dialog")).toHaveCount(0);

  await page.goto("/banker");
  const sheet = page.getByRole("dialog", { name: "¿Quién te acompaña?" });
  await expect(sheet.getByRole("radio")).toHaveCount(6);
  await sheet.getByRole("radio", { name: "Carey" }).check();
  await sheet.getByLabel("Nombre").fill("Nube");
  await page.waitForFunction(() => document.getAnimations().every((a) => a.playState !== "running"));
  await accessible(page);
  await page.screenshot({ path: `screenshots/${info.project.name}-companion-choice.png` });
  await sheet.getByRole("button", { name: "Guardar" }).click();
  await expect(sheet).toHaveCount(0);
  await expect(page.getByRole("heading", { name: "Nube", level: 1 })).toBeVisible();
  await expect(page).toHaveTitle("Nube, Keel");
  await expect(pet(page)).toBeVisible();
  await expect.poll(async () => (await look()).banker).toEqual({ theme: "calico", name: "Nube" });

  // It is of the person: the same on another device, and it does not ask again.
  const other = await another();
  await other.goto("/");
  await expect(other.getByRole("link", { name: "Nube", exact: true })).toBeVisible();
  await expect(pet(other)).toBeVisible();
  await other.goto("/banker");
  await expect(other.getByRole("heading", { name: "Nube", level: 1 })).toBeVisible();
  await expect(other.getByRole("dialog")).toHaveCount(0);
});

test("who says not now is not asked again, and finds it in the settings", async ({ page: admin, browser, playwright, baseURL }, info) => {
  const { page, look } = await someone(admin, browser, playwright, baseURL!, { eggs: { theme: "5" } });
  await page.goto("/banker");
  await page.getByRole("button", { name: "Ahora no" }).click();
  await expect.poll(async () => (await look()).banker).toEqual({ theme: "none" });
  await page.reload();
  await expect(page.getByRole("heading", { name: "Banker", level: 1 })).toBeVisible();
  await page.waitForTimeout(1_000);
  await expect(page.getByRole("dialog")).toHaveCount(0);

  await page.goto("/asistente");
  await expect(page.getByRole("radio", { name: "Ninguna" })).toBeChecked();
  await page.getByRole("radio", { name: "Dragón" }).check();
  await accessible(page);
  await noOverflow(page);
  await page.screenshot({ path: `screenshots/${info.project.name}-companion-settings.png`, fullPage: true });
  await page.locator("form", { has: page.getByRole("group", { name: "Mascota" }) }).getByRole("button", { name: "Guardar" }).click();
  await expect.poll(async () => (await look()).banker).toEqual({ theme: "dragon" });
  await expect(pet(page)).toBeVisible();
  // Without a name it is still the Banker.
  await page.goto("/banker");
  await expect(page.getByRole("heading", { name: "Banker", level: 1 })).toBeVisible();
});

test("without the eggs, the settings say nothing of it", async ({ page: admin, browser, playwright, baseURL }) => {
  const { page } = await someone(admin, browser, playwright, baseURL!, { eggs: { theme: "4" } });
  await page.goto("/asistente");
  await expect(page.getByLabel("Proveedor")).toBeVisible();
  await page.waitForTimeout(500);
  await expect(page.getByText("Mascota")).toHaveCount(0);
});

test("whoever asks for no animations has it quiet", async ({ page: admin, browser, playwright, baseURL }) => {
  const { page } = await someone(admin, browser, playwright, baseURL!, { eggs: { theme: "5" }, banker: { theme: "mutt" } }, { reducedMotion: "reduce" });
  await page.goto("/");
  await expect.poll(() => isDrawn(page)).toBe(true);
  const picture = () => pet(page).evaluate((c: HTMLCanvasElement) => c.toDataURL());
  await page.waitForTimeout(500);
  const [where, how] = [await at(page), await picture()];
  await page.waitForTimeout(4_000);
  expect([await at(page), await picture()]).toEqual([where, how]);
});

test("in the chat it sits over what is written and follows what happens", async ({ page: admin, browser, playwright, baseURL }, info) => {
  const { page } = await someone(admin, browser, playwright, baseURL!, { eggs: { theme: "5" }, banker: { theme: "siamese", name: "Nube" } });
  await put(page.request, "/assistant", {
    provider: "compatible", url: process.env.KEEL_MODEL!, model: "made-up", key: "made-up-key", reads_images: true,
    price: { input: 100_000, cached: 10_000, output: 500_000 }, voice: null, monthly_limit: 5_000_000, keep_days: null, accepted: true,
  });
  await page.goto("/banker");
  const says = page.locator(".companion .says");
  const sits = () =>
    expect.poll(async () => {
      const [b, seat] = [await at(page), (await page.locator(".composer").boundingBox())!];
      return Math.abs(b.y + b.height - seat.y) < 4 && Math.abs(b.x + b.width - seat.x - seat.width) < 8;
    }, { timeout: 12_000 }).toBe(true);
  await sits();
  await page.getByLabel("Mensaje", { exact: true }).fill("Lunch 25000 from North Bank");
  await page.getByRole("button", { name: "Enviar" }).click();
  await expect(page.locator(".proposal")).toBeVisible();
  await expect(says).toHaveText("¿Así está bien?");
  await sits();
  await page.screenshot({ path: `screenshots/${info.project.name}-companion-chat.png` });
  // It does not cover the answer.
  const [card, b] = [(await page.locator(".proposal").boundingBox())!, await at(page)];
  expect(card.y + card.height).toBeLessThanOrEqual(b.y + 14);
  await page.getByRole("button", { name: "Confirmar" }).click();
  await expect(says).toHaveText("¡Listo!");
  await noOverflow(page);
});
