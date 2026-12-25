import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext, type Page } from "@playwright/test";
import { addDays, monthOffset, today } from "../src/shared/lib/dates.ts";
import { createAccount, createExpense, post, unique } from "./data.ts";

const createCategory = async (api: APIRequestContext, name: string, parent_id: string | null = null) =>
  (await post<{ id: string }>(api, "/categories", { name, kind: "expense", parent_id })).id;

/** A month of its own for each test, far from the data of the others. */
const monthAgo = (n: number) => {
  const from = monthOffset(today(), -n);
  return { from, to: addDays(monthOffset(from, 1), -1), path: `/?desde=${from}&hasta=${addDays(monthOffset(from, 1), -1)}` };
};
const section = (page: Page) => page.locator(".by-category");
const row = (page: Page, name: string | RegExp) => section(page).getByRole("link", { name });
const noOverflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

test("bars and pie say the same, and one goes inside a category and back", async ({ page }) => {
  const m = unique();
  const { path, from } = monthAgo(30);
  const account = await createAccount(page.request, `Shares ${m}`, 0);
  const main = await createCategory(page.request, `Hobbies ${m}`);
  const child = await createCategory(page.request, `Music ${m}`, main);
  const spend = (amount: number, category_id: string | null, text: string) => createExpense(page.request, account, amount, `${text} ${m}`, { date: from, category_id });
  await spend(50_000, child, "Guitar");
  await spend(10_000, main, "Paint");
  await spend(40_000, "mercado", "Fruit");
  await spend(-5_000, "viajes", "Refunded trip");
  await page.goto(path);
  await expect(section(page).getByRole("radio", { name: "Barras" })).toBeChecked();
  await expect(row(page, `Hobbies ${m}`)).toContainText(/60\s%.*60\.000/);
  await expect(row(page, "Gastos cotidianos")).toContainText(/40\s%.*40\.000/);
  await expect(section(page).locator(".refunds")).toContainText(/Ocio y desarrollo.*5\.000/s);
  await expect(page.locator(".month-figures .second-total").first()).toContainText("95.000");

  await section(page).getByText("Torta", { exact: true }).click();
  await expect(section(page).locator("svg .slice")).toHaveCount(2);
  await expect(row(page, `Hobbies ${m}`)).toContainText(/60\s%.*60\.000/);
  await expect(section(page).locator("svg")).toContainText("60");
  await page.reload();
  await expect(section(page).getByRole("radio", { name: "Torta" })).toBeChecked();

  // With the keyboard.
  await row(page, `Hobbies ${m}`).focus();
  await page.keyboard.press("Enter");
  const title = section(page).getByRole("heading", { name: `Hobbies ${m}` });
  await expect(title).toBeFocused();
  await expect(section(page)).toContainText(/60\.000.*60\s%.*del total/s);
  await expect(row(page, `Music ${m}`)).toContainText(/83\s%.*50\.000/);
  await row(page, `Hobbies ${m} (general)`).click();
  await expect(page.getByText(`Paint ${m}`)).toBeVisible();
  await expect(page.getByText(`Guitar ${m}`)).toHaveCount(0);
  await page.goBack();
  await expect(title).toBeVisible();
  await row(page, `Music ${m}`).click();
  await expect(page.getByText(`Guitar ${m}`)).toBeVisible();
  await page.goBack();
  await page.goBack();
  await expect(section(page).getByRole("heading", { name: "Por categoría" })).toBeVisible();

  // It stays open from one month to another.
  await row(page, `Hobbies ${m}`).click();
  await page.getByRole("button", { name: "Mes siguiente" }).click();
  await page.getByRole("button", { name: "Mes anterior" }).click();
  await expect(title).toBeVisible();
  await section(page).getByRole("link", { name: "Todas las categorías" }).click();
  await section(page).getByText("Ver tabla").click();
  await expect(section(page).getByRole("row", { name: /Hobbies/ })).toContainText(/60\s%/);
});

test("the pie groups what does not fit in six slices", async ({ page, isMobile }) => {
  const m = unique();
  const { path, from } = monthAgo(33);
  const account = await createAccount(page.request, `Slices ${m}`, 0);
  for (let i = 1; i <= 9; i++) {
    const id = await createCategory(page.request, `Slice ${i} ${m}`);
    await createExpense(page.request, account, i * 1_000, `Thing ${i}`, { date: from, category_id: id });
  }
  await page.addInitScript(() => localStorage.setItem("keel-categories", "pie"));
  await page.goto(path);
  await expect(section(page).locator("svg .slice")).toHaveCount(6);
  await expect(row(page, `Slice 1 ${m}`)).toHaveCount(0);
  const rest = section(page).getByRole("button", { name: /Otras \(4\)/ });
  await rest.click();
  await expect(row(page, `Slice 1 ${m}`)).toBeVisible();
  // A slice points at its row.
  await section(page).locator("svg").scrollIntoViewIfNeeded();
  const box = (await section(page).locator("svg").boundingBox())!;
  const at = [box.x + box.width * 0.6, box.y + box.height * 0.3] as const;
  await (isMobile ? page.touchscreen.tap(...at) : page.mouse.move(...at));
  await expect(section(page).locator('li[data-state="chosen"]')).toContainText(`Slice 9 ${m}`);
});

test("moves a category from the settings, and says why when it cannot", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Moving ${m}`, 100_000);
  const id = await createCategory(page.request, `Chess ${m}`, "ocio");
  await createExpense(page.request, account, 7_000, `Board ${m}`, { category_id: id });
  await page.goto("/finanzas");
  const dialog = page.getByRole("dialog");
  await page.getByRole("button", { name: `Chess ${m}` }).click();
  await expect(dialog.getByLabel("Dentro de")).toHaveValue("ocio");
  await dialog.getByLabel("Dentro de").selectOption({ label: "Ninguna, es principal" });
  await expect(dialog.getByText("Sus movimientos y saldos no cambian.")).toBeVisible();
  await page.waitForTimeout(450);
  await page.screenshot({ path: `screenshots/${test.info().project.name}-move-category.png` });
  await dialog.getByRole("button", { name: "Guardar categoría" }).click();
  await expect(page.getByText("Categoría guardada")).toBeVisible();
  await createCategory(page.request, `Clocks ${m}`, id);
  await page.reload();
  await page.getByRole("button", { name: `Chess ${m}` }).click();
  await expect(dialog.getByLabel("Dentro de")).toBeDisabled();
  await expect(dialog.getByText("Tiene subcategorías")).toBeVisible();
  await page.goto(`/movimientos?category_id=${id}`);
  await expect(page.getByText(`Board ${m}`)).toBeVisible();
});

test("creates a category inside another one, archives it and brings it back", async ({ page }) => {
  const name = `Puzzles ${unique()}`;
  const saved = async () => {
    const all: { name: string; kind: string; parent_id: string | null; archived: boolean }[] = await (await page.request.get("/api/categories")).json();
    const { kind, parent_id, archived } = all.find((c) => c.name === name)!;
    return { kind, parent_id, archived };
  };
  await page.goto("/finanzas");
  await page.getByRole("button", { name: "Agregar categoría" }).click();
  // The notices are dialogs too.
  const dialog = page.getByRole("dialog", { name: /^(Agregar|Editar) categoría$/ });
  await dialog.getByRole("button", { name: "Guardar categoría" }).click();
  await expect(dialog.getByText("Escribe el nombre de la categoría.")).toBeVisible();
  await dialog.getByLabel("Nombre").fill(name);
  await dialog.getByLabel("Dentro de").selectOption("ocio");
  await dialog.getByRole("button", { name: "Guardar categoría" }).click();
  await expect(page.getByText("Categoría guardada")).toBeVisible();
  await expect(dialog).toBeHidden();
  expect(await saved()).toEqual({ kind: "expense", parent_id: "ocio", archived: false });
  await page.getByRole("button", { name }).click();
  await dialog.getByRole("button", { name: "Archivar categoría" }).click();
  await expect(page.getByText("Categoría archivada")).toBeVisible();
  await expect(dialog).toBeHidden();
  expect(await saved()).toEqual({ kind: "expense", parent_id: "ocio", archived: true });
  await page.getByRole("button", { name: `${name} (archivada)` }).click();
  await dialog.getByRole("button", { name: "Reactivar categoría" }).click();
  await expect(page.getByText("Categoría reactivada")).toBeVisible();
  expect(await saved()).toEqual({ kind: "expense", parent_id: "ocio", archived: false });
});

test("the settings of the categories are read by their headings", async ({ page }) => {
  await page.goto("/finanzas");
  const categories = page.getByRole("region", { name: "Categorías" });
  await expect(categories.getByRole("list", { name: "Gastos" }).getByRole("button", { name: "Mercado", exact: true })).toBeVisible();
  await expect(categories.getByRole("list", { name: "Ingresos" })).toBeVisible();
  await expect(page.getByRole("heading", { level: 1 })).toHaveCount(1);
  const r = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa", "best-practice"]).analyze();
  expect(r.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`)).toEqual([]);
});

test("brings the categories of Cashew and not its transactions", async ({ page }) => {
  const m = unique();
  const id = await createCategory(page.request, `Hobby ${m}`, "ocio");
  const count = async () => (await (await page.request.get("/api/accounts")).json()).length;
  const accounts = await count();
  const text = ["account,amount,income,type,category name,subcategory name", `Bank,-10,false,,Hobby ${m},Cards ${m}`, `Bank,-10,false,,Hobby ${m},Dice ${m}`, `Bank,-10,false,,Garden ${m},`].join("\n");
  const choose = async () => {
    await page.goto("/importar");
    await page.getByLabel("Archivos").setInputFiles({ name: "cashew.csv", mimeType: "text/csv", buffer: Buffer.from(text) });
  };
  await choose();
  await expect(page.getByText("Saldrá de Ocio y desarrollo")).toBeVisible();
  await page.getByLabel(`Dice ${m}`).uncheck();
  await page.screenshot({ path: `screenshots/${test.info().project.name}-cashew.png`, fullPage: true });
  await page.getByRole("button", { name: "Crear 1 categoría" }).click();
  await expect(page.getByText("1 categoría en Keel")).toBeVisible();
  const all: { id: string; name: string; parent_id: string | null }[] = await (await page.request.get("/api/categories")).json();
  expect(all.find((c) => c.id === id)!.parent_id).toBeNull();
  expect(all.find((c) => c.name === `Cards ${m}`)!.parent_id).toBe(id);
  expect(all.some((c) => [`Dice ${m}`, `Garden ${m}`].includes(c.name))).toBe(false);
  expect(await count()).toBe(accounts);
  await choose();
  await expect(page.getByLabel(`Dice ${m}`)).toBeVisible();
  await expect(page.getByLabel(`Cards ${m}`)).toHaveCount(0);
});

for (const theme of ["light", "dark"] as const) {
  test(`categories in ${theme} theme: accessible and without overflow`, async ({ page, isMobile }, info) => {
    const m = unique();
    const { path, from } = monthAgo(theme === "light" ? 36 : 39);
    const account = await createAccount(page.request, `Look ${m}`, 0);
    const spend = (amount: number, category_id: string | null) => createExpense(page.request, account, amount, "Thing", { date: from, category_id });
    const main = await createCategory(page.request, `Games ${m}`);
    for (const [name, amount] of [["Arcade", 190_000], ["Board games with an unusually long name", 84_000], ["Cards", 26_000]] as const) await spend(amount, await createCategory(page.request, name, main));
    for (const [id, amount] of [["mercado", 900_000], ["servicios", 600_000], ["educacion", 140_000], ["mascotas", 45_000], ["comisiones", 9_000], ["familia", 2_000], ["regalos-y-donaciones", 6_000]] as const) await spend(amount, id);
    await spend(1_000, null);
    await page.addInitScript((t) => localStorage.setItem("keel-theme", t), theme);
    if (!isMobile) await page.setViewportSize({ width: 1600, height: 1000 });
    await page.goto(path);
    for (const view of ["Barras", "Torta"]) {
      await section(page).getByText(view, { exact: true }).click();
      for (const inside of [false, true]) {
        if (inside) await row(page, `Games ${m}`).click();
        await page.mouse.move(0, 0);
        await page.waitForTimeout(300);
        await section(page).screenshot({ path: `screenshots/${info.project.name}-${theme}-categories-${view === "Torta" ? "pie" : "bars"}${inside ? "-inside" : ""}.png` });
        expect(await noOverflow(page)).toBe(0);
        const r = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"]).analyze();
        expect(r.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`)).toEqual([]);
        if (inside) await section(page).getByRole("link", { name: "Todas las categorías" }).click();
      }
    }
  });
}
