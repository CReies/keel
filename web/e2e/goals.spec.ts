import { expect, test, type Page } from "@playwright/test";
import type { GoalList } from "../src/api/types/goals/GoalList";
import { balance, createAccount, createExpense, createGoal, put, unique } from "./data.ts";

const money = (text: string) => new RegExp(`\\$\\s${text.replaceAll(".", "\\.")}(?![.,]?\\d)`);
/** The open form. The notices are dialogs too. */
const dialog = (page: Page) => page.locator(".sheet");

/** What is left without a goal in an account, checking that nothing is counted twice. */
async function free(page: Page, account: string): Promise<number> {
  const list: GoalList = await (await page.request.get("/api/goals")).json();
  const a = list.accounts.find((x) => x.name === account)!;
  const covered = list.goals.flatMap((g) => g.places).filter((p) => p.account_id === a.account_id).reduce((s, p) => s + p.covered, 0);
  expect(covered + a.free).toBe(a.value);
  return a.free / 100;
}

test("creates a goal and spreads it over two accounts", async ({ page }) => {
  const m = unique();
  await createAccount(page.request, `Bank ${m}`, 2_000_000);
  await createAccount(page.request, `Box ${m}`, 300_000);
  await page.goto("/objetivos");
  await page.getByRole("button", { name: "Agregar objetivo" }).click();
  await dialog(page).getByRole("button", { name: "Guardar objetivo" }).click();
  await expect(dialog(page).getByText("Escribe para qué ahorras.")).toBeVisible();
  await dialog(page).getByLabel("Nombre").fill(`Trip ${m}`);
  await dialog(page).getByLabel("Necesito").fill("1800000");
  await dialog(page).getByRole("button", { name: "Guardar objetivo" }).click();
  await expect(page.getByRole("heading", { name: `Trip ${m}` })).toBeVisible();

  await page.getByRole("button", { name: "Asignar dinero" }).click();
  await dialog(page).getByLabel(`Cómo asignar de Bank ${m}`).selectOption("percent");
  await dialog(page).getByLabel(`Bank ${m}`, { exact: true }).fill("25");
  await dialog(page).getByLabel(`Box ${m}`, { exact: true }).fill("100000");
  await dialog(page).getByRole("button", { name: "Guardar reparto" }).click();
  await expect(dialog(page)).toBeHidden();
  await expect(page.getByText(/Faltan/)).toContainText(money("1.200.000"));
  expect(await free(page, `Bank ${m}`)).toBe(1_500_000);
  expect(await free(page, `Box ${m}`)).toBe(200_000);
  expect(await balance(page, `Bank ${m}`)).toBe(2_000_000);
});

test("the same peso does not fit in two goals", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 1_000_000);
  const first = await createGoal(page.request, `One ${m}`, 900_000, { [bank]: 700_000 });
  const second = await createGoal(page.request, `Two ${m}`, 900_000);
  await page.goto(`/objetivo?id=${second}`);
  await page.getByRole("button", { name: "Asignar dinero" }).click();
  await expect(dialog(page).getByText(`Puedes asignar hasta $\u00a0300.000.`)).toBeVisible();
  await dialog(page).getByLabel(`Bank ${m}`, { exact: true }).fill("300001");
  await dialog(page).getByRole("button", { name: "Guardar reparto" }).click();
  await expect(dialog(page).getByRole("alert")).toContainText(`«Bank ${m}» no tiene tanto dinero sin objetivo.`);
  await dialog(page).getByLabel(`Bank ${m}`, { exact: true }).fill("300000");
  await dialog(page).getByRole("button", { name: "Guardar reparto" }).click();
  await expect(dialog(page)).toBeHidden();
  expect(await free(page, `Bank ${m}`)).toBe(0);

  // When the money goes away, it says what is short instead of counting it twice.
  await createExpense(page.request, bank, 600_000, `Surprise ${m}`);
  expect(await free(page, `Bank ${m}`)).toBe(0);
  await page.goto(`/objetivo?id=${second}`);
  await expect(page.getByText(/ya no tienen/)).toContainText(money("300.000"));
  await page.goto(`/objetivo?id=${first}`);
  await expect(page.getByText(/ya no tienen/)).toContainText(money("300.000"));
});

test("ends with a purchase, even if the answer is lost, and is undone", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 1_000_000);
  const id = await createGoal(page.request, `Bicycle ${m}`, 800_000, { [bank]: 800_000 });
  await page.goto(`/objetivo?id=${id}`);
  await page.getByRole("button", { name: "Terminar", exact: true }).click();
  await dialog(page).getByLabel("Costó").fill("750000");
  await expect(dialog(page).getByLabel("Pagaste con")).toHaveValue(bank);
  await page.route("**/closing", async (r) => {
    await r.fetch();
    await r.abort();
  }, { times: 1 });
  await dialog(page).getByRole("button", { name: "Terminar objetivo" }).click();
  await expect(page.getByText(/La compra costó/)).toContainText(money("750.000"));
  expect(await balance(page, `Bank ${m}`)).toBe(250_000);
  expect(await free(page, `Bank ${m}`)).toBe(250_000);
  await page.reload();
  await page.getByRole("button", { name: "Volver a abrir" }).click();
  await expect(page.getByRole("button", { name: "Terminar", exact: true })).toBeVisible();
  expect(await balance(page, `Bank ${m}`)).toBe(1_000_000);
  expect(await free(page, `Bank ${m}`)).toBe(200_000);
});

test("ends with an expense that was already recorded and is deleted", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 1_000_000);
  await createExpense(page.request, bank, 400_000, `Fridge ${m}`);
  const id = await createGoal(page.request, `Kitchen ${m}`, 500_000, { [bank]: 500_000 });
  await page.goto(`/objetivo?id=${id}`);
  await page.getByRole("button", { name: "Terminar", exact: true }).click();
  await dialog(page).getByLabel("¿Compraste algo con este ahorro?").selectOption({ label: "Ya la registré" });
  await dialog(page).getByLabel("Buscar el movimiento").fill(m);
  await dialog(page).getByRole("radio", { name: new RegExp(`Fridge ${m}`) }).check();
  await dialog(page).getByRole("button", { name: "Terminar objetivo" }).click();
  await expect(page.getByText(/La compra costó/)).toContainText(money("400.000"));
  expect(await balance(page, `Bank ${m}`)).toBe(600_000);
  await page.getByRole("button", { name: "Eliminar", exact: true }).click();
  await page.getByRole("button", { name: /^Sí, eliminar/ }).click();
  await expect(page.getByRole("heading", { name: "Objetivos" })).toBeVisible();
  await expect(page.getByText(`Kitchen ${m} eliminado`)).toBeVisible();
  expect(await balance(page, `Bank ${m}`)).toBe(600_000);
});

test("a purchase cannot be of the category that the system uses", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 1_000_000);
  const id = await createGoal(page.request, `Chair ${m}`, 500_000, { [bank]: 500_000 });
  await page.goto(`/objetivo?id=${id}`);
  await page.getByRole("button", { name: "Terminar", exact: true }).click();
  const category = dialog(page).getByLabel("Categoría");
  await expect(category.getByRole("option", { name: "Mercado", exact: true })).toBeAttached();
  await expect(category.getByRole("option", { name: "4x1000" })).toHaveCount(0);
});

test("an emergency fund goes by stages and says how long it lasts", { tag: "@server" }, async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 1_000_000);
  await page.goto("/objetivos");
  await page.getByRole("button", { name: "Agregar objetivo" }).click();
  await dialog(page).getByText("Emergencias").click();
  await dialog(page).getByLabel("Meses de gastos que cubre").selectOption("6");
  await expect(dialog(page).getByLabel("6 meses", { exact: true })).toHaveCount(0);
  await dialog(page).getByLabel("3 meses", { exact: true }).check();
  await dialog(page).getByLabel("Nombre").fill(`Fund ${m}`);
  await dialog(page).getByLabel("Necesito").fill("1200000");
  await dialog(page).getByRole("button", { name: "Guardar objetivo" }).click();
  await expect(page.getByRole("heading", { name: `Fund ${m}` })).toBeVisible();
  await expect(page.getByText(/^Próxima etapa, 3 meses/)).toContainText(money("600.000"));

  const id = new URL(page.url()).searchParams.get("id")!;
  await put(page.request, `/goals/${id}/shares`, { version: 1, shares: [{ account_id: bank, share: { by: "amount", amount: 700_000_00 } }] });
  await page.reload();
  const stages = page.getByRole("region", { name: "Etapas" }).getByRole("listitem");
  await expect(stages).toHaveCount(2);
  await expect(stages.first()).toContainText("Lista");
  await expect(stages.last()).toContainText(money("500.000"));
  await expect(page.getByText(/^Próxima etapa/)).toBeHidden();

  // How long it lasts comes from the expenses of the complete months.
  await page.route("**/api/goals", async (r) => {
    const response = await r.fetch();
    const list: GoalList = await response.json();
    for (const g of list.goals) if (g.id === id) g.covers = 35;
    await r.fulfill({ response, json: list });
  });
  await page.reload();
  await expect(page.getByText("Te alcanza para 3,5 meses de gastos.")).toBeVisible();
  await page.request.delete(`/api/goals/${id}?version=2`);
});

test("a goal has stages in money", async ({ page }) => {
  const m = unique();
  const id = await createGoal(page.request, `Trip ${m}`, 1_000_000);
  await page.goto(`/objetivo?id=${id}`);
  await page.getByRole("button", { name: "Editar" }).click();
  await dialog(page).getByRole("button", { name: "Agregar etapa" }).click();
  await dialog(page).getByLabel("Etapa 1", { exact: true }).fill("1000000");
  await dialog(page).getByRole("button", { name: "Guardar objetivo" }).click();
  await expect(dialog(page).getByRole("alert")).toContainText("menor que la meta");
  await dialog(page).getByLabel("Etapa 1", { exact: true }).fill("400000");
  await dialog(page).getByRole("button", { name: "Guardar objetivo" }).click();
  await expect(dialog(page)).toBeHidden();
  await expect(page.getByText(/^Próxima etapa/)).toContainText(money("400.000"));
  await page.getByRole("button", { name: "Editar" }).click();
  await dialog(page).getByRole("button", { name: "Quitar la etapa 1" }).click();
  await dialog(page).getByRole("button", { name: "Guardar objetivo" }).click();
  await expect(dialog(page)).toBeHidden();
  await expect(page.getByRole("region", { name: "Etapas" })).toHaveCount(0);
});
