import { expect, test, type Page } from "@playwright/test";
import { createAccount, createExpense, unique, balance } from "./data.ts";

const plain = (s: string | null) => (s ?? "").replaceAll("\u00a0", " ");

async function openSheet(page: Page, kind = "Gasto") {
  await page.getByRole("button", { name: /^Registrar/ }).click();
  const sheet = page.getByRole("dialog", { name: "Registrar" });
  await expect(sheet.getByLabel(/^Monto en/)).toBeFocused();
  if (kind !== "Gasto") await sheet.getByText(kind, { exact: true }).click();
  return sheet;
}

test("records an expense with amount, category and save", async ({ page }) => {
  const account = `Quick ${unique()}`;
  await createAccount(page.request, account, 100_000);
  await page.goto("/");
  const sheet = await openSheet(page);
  await page.keyboard.type("12500");
  await expect(sheet.getByLabel(/^Monto en/)).toHaveValue("12.500");
  await sheet.getByRole("button", { name: "Comida" }).click();
  await sheet.getByLabel("Cuenta").selectOption({ label: account });
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("Gasto guardado")).toBeVisible();
  expect(await balance(page, account)).toBe(87_500);
  await page.getByRole("button", { name: "Deshacer" }).click();
  await expect(page.getByText("Gasto sin guardar")).toBeVisible();
  expect(await balance(page, account)).toBe(100_000);
});

test("explains what is missing and moves focus to the amount", async ({ page }) => {
  await page.goto("/");
  const sheet = await openSheet(page);
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(sheet.getByText("Escribe el monto.")).toBeVisible();
  await expect(sheet.getByLabel(/^Monto en/)).toBeFocused();
});

test("the cursor is kept when correcting in the middle of the amount", async ({ page }) => {
  await page.goto("/");
  const sheet = await openSheet(page);
  const amount = sheet.getByLabel(/^Monto en/);
  await page.keyboard.type("1234567");
  await page.keyboard.press("ArrowLeft");
  await page.keyboard.press("ArrowLeft");
  await page.keyboard.press("Backspace");
  await expect(amount).toHaveValue("123.467");
  await page.keyboard.type("9");
  await expect(amount).toHaveValue("1.234.967");
  await page.keyboard.press("End");
  await page.keyboard.type(".5");
  await expect(amount).toHaveValue("1.234.967,5");
});

test("if the response is lost, it is sent again without duplicating", async ({ page }) => {
  const account = `Signal ${unique()}`;
  await createAccount(page.request, account, 50_000);
  await page.goto("/");
  const sheet = await openSheet(page);
  await page.keyboard.type("8000");
  await sheet.getByLabel("Cuenta").selectOption({ label: account });
  // The server saves, but the phone never finds out.
  await page.route("**/api/transactions", async (r) => {
    await r.fetch();
    await r.abort();
  }, { times: 1 });
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("1 movimiento enviado")).toBeVisible();
  expect(await balance(page, account)).toBe(42_000);
});

test("transfers with 4x1000 and converts dollars with the pesos typed", async ({ page }) => {
  const [source, target, dollars] = [`Origen ${unique()}`, `Destino ${unique()}`, `USD ${unique()}`];
  await createAccount(page.request, source, 1_000_000, "COP", true);
  await createAccount(page.request, target, 0);
  await createAccount(page.request, dollars, 200, "USD");
  await page.goto("/");
  let sheet = await openSheet(page, "Transferencia");
  await sheet.getByLabel(/^Monto en/).fill("500000");
  await sheet.getByLabel("Desde").selectOption({ label: source });
  await sheet.getByLabel("Hacia").selectOption({ label: target });
  await expect(sheet.getByLabel("Sumar el 4x1000")).toBeChecked();
  await sheet.getByRole("button", { name: "Guardar transferencia" }).click();
  await expect(page.getByText("Transferencia guardada")).toBeVisible();
  expect([await balance(page, source), await balance(page, target)]).toEqual([498_000, 500_000]);

  sheet = await openSheet(page, "Transferencia");
  await sheet.getByLabel("Desde").selectOption({ label: dollars });
  await sheet.getByLabel("Hacia").selectOption({ label: target });
  await sheet.getByLabel("Sale en dólares").fill("100");
  await sheet.getByLabel("Llega en pesos").fill("345.050");
  await expect(sheet.getByText(/Tasa:/)).toHaveText(/3\.450,50 por USD/);
  await sheet.getByRole("button", { name: "Guardar transferencia" }).click();
  await expect(sheet).toBeHidden();
  expect([await balance(page, dollars), await balance(page, target)]).toEqual([100, 845_050]);
});

test("edits, deletes and restores a transaction", async ({ page }) => {
  const m = unique();
  const account = `Edition ${m}`;
  await createExpense(page.request, await createAccount(page.request, account, 0), 3_000, `Bread ${m}`);
  await page.goto(`/movimientos?text=${m}`);
  await page.getByRole("button", { name: new RegExp(`Bread ${m}`) }).click();
  const sheet = page.getByRole("dialog");
  await expect(sheet.getByLabel(/^Monto en/)).toHaveValue("3.000");
  await sheet.getByLabel(/^Monto en/).fill("4500");
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("−$ 4.500")).toBeVisible();
  await page.getByRole("button", { name: new RegExp(`Bread ${m}`) }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Eliminar" }).click();
  await expect(page.getByText("Ningún movimiento coincide")).toBeVisible();
  await page.getByRole("button", { name: "Deshacer" }).click();
  await expect(page.getByText("−$ 4.500")).toBeVisible();
});

test("changes several at once and filters", async ({ page, isMobile }) => {
  const m = unique();
  const id = await createAccount(page.request, `Assorted ${m}`, 0);
  for (const n of [1, 2, 3]) await createExpense(page.request, id, n * 1000, `Batch ${m} ${n}`);
  await page.goto("/movimientos");
  await page.getByRole("searchbox").fill(`batch ${m}`);
  await expect(page).toHaveURL(new RegExp(`text=batch`));
  await expect(page.getByText(new RegExp(`Batch ${m} \\d`))).toHaveCount(3);
  if (isMobile) await page.getByRole("button", { name: "Seleccionar" }).click();
  for (const n of [1, 2]) await page.getByRole("checkbox", { name: new RegExp(`Batch ${m} ${n}`) }).click();
  await expect(page.getByText("2 seleccionados")).toBeVisible();
  await page.getByRole("button", { name: "Cambiar", exact: true }).click();
  await page.getByRole("dialog").getByLabel("Categoría", { exact: true }).selectOption({ label: "Salud" });
  await page.getByRole("button", { name: "Cambiar categoría" }).click();
  await expect(page.getByText("2 movimientos actualizados")).toBeVisible();
  if (isMobile) await page.getByRole("button", { name: /^Filtros/ }).click();
  await page.getByLabel("Categoría", { exact: true }).selectOption({ label: "Salud" });
  if (isMobile) await page.getByRole("button", { name: "Ver movimientos" }).click();
  await expect(page.getByText(new RegExp(`Batch ${m} \\d`))).toHaveCount(2);

  // What is deleted takes its row away, but not the way back.
  if (isMobile) await page.getByRole("button", { name: "Seleccionar" }).click();
  for (const n of [1, 2]) await page.getByRole("checkbox", { name: new RegExp(`Batch ${m} ${n}`) }).click();
  await page.getByRole("button", { name: "Eliminar", exact: true }).click();
  await expect(page.getByText("2 movimientos eliminados")).toBeVisible();
  await page.getByRole("button", { name: "Deshacer" }).click();
  await expect(page.getByText(new RegExp(`Batch ${m} \\d`))).toHaveCount(2);
});

test("creates an account, fixes its opening balance and archives it at zero", async ({ page }) => {
  const name = `New ${unique()}`;
  await page.goto("/cuentas");
  await page.getByRole("button", { name: "Agregar cuenta" }).click();
  await page.getByLabel("Nombre").fill(name);
  await page.getByLabel("Saldo inicial").fill("-25000");
  await page.getByRole("button", { name: "Guardar cuenta" }).click();
  await expect(page.getByText("Cuenta guardada")).toBeVisible();
  expect(await balance(page, name)).toBe(-25_000);
  await page.getByRole("link", { name: new RegExp(name) }).click();
  await page.getByRole("button", { name: "Editar", exact: true }).click();
  await page.getByRole("button", { name: "Archivar cuenta" }).click();
  await expect(page.getByRole("alert")).toContainText("todavía tiene saldo");
  await page.getByRole("button", { name: "Corregir saldo inicial" }).click();
  await page.getByRole("dialog").getByLabel(/^Monto en/).fill("0");
  await page.getByRole("button", { name: "Guardar saldo inicial" }).click();
  await expect(page.getByText("Saldo inicial guardado")).toBeVisible();
  await page.getByRole("button", { name: "Editar", exact: true }).click();
  await page.getByRole("button", { name: "Archivar cuenta" }).click();
  await expect(page.getByText("Cuenta archivada")).toBeVisible();
});

test("hides the amounts and remembers it", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByText("North Bank")).toBeVisible();
  await page.getByRole("button", { name: "Ocultar montos" }).click();
  await page.reload();
  await expect(page.getByText("North Bank")).toBeVisible();
  // The prices of the currencies are public.
  expect(plain(await page.locator("main").textContent()).replace(/(Dólar|Euro) a \$ [\d.,]+/g, "")).not.toMatch(/\$ \d/);
  await page.getByRole("button", { name: "Mostrar montos" }).click();
  expect(plain(await page.locator("main").textContent())).toMatch(/\$ \d/);
});

test("keyboard: N records, Escape closes and / searches", async ({ page, isMobile }) => {
  test.skip(isMobile, "Shortcuts belong to the computer");
  await page.goto("/");
  await expect(page.getByText("North Bank")).toBeVisible();
  await page.keyboard.press("n");
  await expect(page.getByRole("dialog").getByLabel(/^Monto en/)).toBeFocused();
  await expect(page.getByRole("dialog").getByLabel(/^Monto en/)).toHaveValue("");
  await page.keyboard.press("Escape");
  await expect(page.getByRole("dialog")).toBeHidden();
  await page.keyboard.press("/");
  await expect(page.getByRole("searchbox")).toBeFocused();
});

test("the sheet closes when swiped down", async ({ page, isMobile }) => {
  test.skip(!isMobile, "The gesture belongs to the phone");
  await page.goto("/");
  await openSheet(page);
  await page.waitForTimeout(450);
  const c = await page.context().newCDPSession(page);
  const touch = (type: "touchStart" | "touchMove" | "touchEnd", y?: number) =>
    c.send("Input.dispatchTouchEvent", { type, touchPoints: y === undefined ? [] : [{ x: 150, y }] });
  const box = (await page.getByRole("dialog").boundingBox())!;
  await touch("touchStart", box.y + 24);
  for (let y = 40; y <= 480; y += 40) await touch("touchMove", box.y + y);
  await touch("touchEnd");
  await expect(page.getByRole("dialog")).toBeHidden();
});

test("after logging out nothing stays in view", async ({ browser, baseURL }) => {
  const ctx = await browser.newContext({ baseURL: baseURL!, storageState: { cookies: [], origins: [] } });
  const page = await ctx.newPage();
  await page.goto("/movimientos");
  await expect(page.getByLabel("Contraseña", { exact: true })).toBeVisible();
  await page.getByLabel("Usuario").fill("admin");
  await page.getByLabel("Contraseña", { exact: true }).fill("a made-up password");
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Movimientos" })).toBeVisible();
  await page.goto("/mi-cuenta");
  await page.getByRole("button", { name: "Cerrar sesión" }).click();
  await expect(page.getByLabel("Contraseña", { exact: true })).toBeVisible();
  await ctx.close();
});
