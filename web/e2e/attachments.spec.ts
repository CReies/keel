import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";
import { createAccount, unique } from "./data.ts";

const PDF = { name: "Factura ñ.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.4 made up") };
/** A drawn photo: nothing in it is real. */
const photo = async (page: Page) => ({
  name: "receipt.png",
  mimeType: "image/png",
  buffer: Buffer.from(
    await page.evaluate(() => {
      const c = document.createElement("canvas");
      [c.width, c.height] = [600, 900];
      const x = c.getContext("2d")!;
      x.fillStyle = "#cde";
      x.fillRect(0, 0, 600, 900);
      return c.toDataURL("image/png").split(",")[1]!;
    }),
    "base64",
  ),
});

test("a transaction keeps its photos and documents", async ({ page }, info) => {
  const m = unique();
  await createAccount(page.request, `Papers ${m}`, 100_000);
  await page.goto("/movimientos");
  await page.getByRole("button", { name: /^Registrar/ }).first().click();
  const sheet = page.getByRole("dialog", { name: "Registrar" });
  await sheet.getByLabel(/^Monto en/).fill("9000");
  await sheet.getByLabel("Cuenta").selectOption({ label: `Papers ${m}` });
  await sheet.getByLabel("Descripción").fill(`Paper ${m}`);
  await sheet.getByLabel("Archivos").setInputFiles([await photo(page), PDF, { ...PDF, name: "huge.bin", buffer: Buffer.alloc(10 * 1024 * 1024 + 1) }]);
  await expect(sheet.getByRole("alert")).toContainText("hasta 10 MB");
  await expect(sheet.locator(".file")).toHaveCount(2);
  await expect(sheet.locator(".file img")).toBeVisible();
  await sheet.locator(".attachments").scrollIntoViewIfNeeded();
  await page.waitForFunction(() => document.getAnimations().every((a) => a.playState !== "running"));
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
  await page.screenshot({ path: `screenshots/${info.project.name}-attachments.png` });
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(sheet).toBeHidden();

  await page.goto(`/movimientos?text=${m}`);
  await expect(page.locator("main")).toContainText("2 adjuntos");
  await page.getByText(`Paper ${m}`).click();
  const edit = page.getByRole("dialog", { name: "Editar gasto" });
  await expect(edit.locator(".file").first()).toContainText("receipt.jpg");
  // The photo is the one of Keel, seen in the page.
  await expect.poll(() => edit.locator(".file img").evaluate((i: HTMLImageElement) => i.naturalWidth)).toBe(600);
  const href = await edit.getByRole("link", { name: /Factura ñ\.pdf/ }).getAttribute("href");
  expect((await page.request.get(href!)).headers()["content-type"]).toBe("application/pdf");

  await edit.getByRole("button", { name: "Quitar Factura ñ.pdf" }).click();
  // Nothing changes until it is saved.
  expect((await page.request.get(href!)).status()).toBe(200);
  await edit.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.locator("main")).toContainText("1 adjunto");
  await expect.poll(async () => (await page.request.get(href!)).status()).toBe(404);
});
