import { expect, test } from "@playwright/test";
import { accessible, at, door, isDrawn, noOverflow, pet, someone } from "./companion.ts";

test("it answers, is thrown, lands and is taken to its door", async ({ page: admin, browser, playwright, baseURL }, info) => {
  const errors: string[] = [];
  const { page } = await someone(admin, browser, playwright, baseURL!, { eggs: { theme: "5" }, banker: { theme: "calico", name: "Nube" } });
  page.on("pageerror", (e) => errors.push(e.message));
  await page.goto("/cuentas");
  await expect(pet(page)).toBeVisible();
  await expect.poll(() => isDrawn(page)).toBe(true);
  await page.screenshot({ path: `screenshots/${info.project.name}-companion.png` });

  const grab = async () => {
    const b = await at(page);
    await page.mouse.move(b.x + 32, b.y + 26);
    await page.mouse.down();
  };
  await grab();
  await page.mouse.move(200, 300, { steps: 6 });
  await expect.poll(async () => Math.abs((await at(page)).x + 32 - 200)).toBeLessThan(3);
  await page.screenshot({ path: `screenshots/${info.project.name}-companion-held.png` });
  await page.waitForTimeout(150);
  await page.mouse.up();
  await page.waitForTimeout(1_200);
  const { width, height } = page.viewportSize()!;
  const landed = await at(page);
  expect(landed.x).toBeGreaterThanOrEqual(-1);
  expect(landed.x + landed.width).toBeLessThanOrEqual(width + 1);
  expect(landed.y + landed.height).toBeLessThanOrEqual(height + 1);
  await noOverflow(page);

  // It may be walking: it is touched where it is. The first time, it tells how to put it away.
  await grab();
  await page.mouse.up();
  await expect(page.locator(".companion .says")).toHaveText("Llévame a mi puerta para guardarme");
  await expect(door(page)).toHaveClass(/\bon\b/);

  // Next to the door it opens, and away from it, it closes.
  await grab();
  await page.mouse.move(200, 300, { steps: 6 });
  await expect(door(page)).not.toHaveClass(/open/);
  await page.waitForTimeout(250);
  const home = (await door(page).boundingBox())!;
  await page.mouse.move(home.x + home.width / 2, home.y + home.height / 2, { steps: 6 });
  await expect(door(page)).toHaveClass(/open/);
  await page.screenshot({ path: `screenshots/${info.project.name}-companion-door.png` });
  await page.mouse.up();
  await expect(pet(page)).toHaveCount(0);
  await expect(page.getByText("Nube está en casa.")).toBeVisible();
  await page.getByRole("button", { name: "Deshacer" }).click();
  await expect(pet(page)).toBeVisible();
  await page.goto("/asistente");
  await page.getByLabel("Que ande por la pantalla en este dispositivo").uncheck();
  await expect(pet(page)).toHaveCount(0);
  await page.reload();
  await expect(page.getByLabel("Que ande por la pantalla en este dispositivo")).not.toBeChecked();
  await expect(pet(page)).toHaveCount(0);
  expect(errors).toEqual([]);
});

test("it is pulled out of its icon, and a touch still goes to the chat", async ({ page: admin, browser, playwright, baseURL }, info) => {
  const { page } = await someone(admin, browser, playwright, baseURL!, { eggs: { theme: "5" }, banker: { theme: "dragon", name: "Nube" } });
  await page.addInitScript(() => localStorage.getItem("keel-companion") ?? localStorage.setItem("keel-companion", "away"));
  await page.goto("/");
  const icon = info.project.name === "desktop" ? page.getByRole("button", { name: "Chat con Nube" }) : page.getByRole("link", { name: "Nube", exact: true });
  await expect(icon.locator(".face")).toBeVisible();
  await accessible(page);
  await page.waitForTimeout(500);
  await expect(pet(page)).toHaveCount(0);
  await page.screenshot({ path: `screenshots/${info.project.name}-companion-home.png` });
  const pull = async (to: { x: number; y: number }) => {
    const b = (await icon.boundingBox())!;
    await page.mouse.move(b.x + 20, b.y + b.height / 2);
    await page.mouse.down();
    await page.mouse.move(b.x + 5, b.y + b.height / 2 - 20, { steps: 3 });
    await expect(pet(page)).toBeVisible();
    await page.mouse.move(to.x, to.y, { steps: 6 });
  };
  await pull({ x: 220, y: 330 });
  await expect.poll(async () => Math.abs((await at(page)).x + 32 - 220)).toBeLessThan(3);
  await page.mouse.up();
  await expect(door(page)).not.toHaveClass(/\bon\b/);
  await expect(pet(page)).toBeVisible();
  expect(new URL(page.url()).pathname).toBe("/");
  await page.reload();
  await expect(pet(page)).toBeVisible();

  await icon.click();
  if (info.project.name === "desktop") await expect(page.getByRole("dialog", { name: "Nube" })).toBeVisible();
  else await expect(page).toHaveURL(/\/banker$/);
});
