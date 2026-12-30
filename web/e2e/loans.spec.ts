import { expect, test, type Page } from "@playwright/test";
import type { Account } from "../src/api/types/accounts/Account";
import { today } from "../src/shared/lib/dates.ts";
import { balance, createAccount, createLoan, payLoan, post, unique } from "./data.ts";

const money = (text: string) => new RegExp(`\\$\\s${text.replaceAll(".", "\\.")}(?![.,]?\\d)`);
/** The open form. The notices are dialogs too. */
const dialog = (page: Page) => page.locator(".sheet");
const history = (page: Page) => page.getByRole("region", { name: "Movimientos" });

/** What the accounts of a test are worth together. */
async function worth(page: Page, m: string): Promise<number> {
  const accounts: Account[] = await (await page.request.get("/api/accounts")).json();
  return accounts.filter((a) => a.name.includes(m)).reduce((s, a) => s + a.value, 0) / 100;
}

test("borrows, pays with interest even if the answer is lost, and undoes it", { tag: "@server" }, async ({ page }) => {
  const m = unique();
  await createAccount(page.request, `Bank ${m}`, 500_000);
  await page.goto("/prestamos");
  await page.getByRole("button", { name: "Agregar préstamo" }).click();
  await dialog(page).getByRole("button", { name: "Guardar préstamo" }).click();
  await expect(dialog(page).getByText("Escribe a quién le debes.")).toBeVisible();
  await dialog(page).getByLabel("A quién").fill(`Credit ${m}`);
  await dialog(page).getByLabel("El dinero llegó a").selectOption({ label: `Bank ${m}` });
  await dialog(page).getByLabel("Monto").fill("1000000");
  await dialog(page).getByRole("button", { name: "Guardar préstamo" }).click();
  await expect(page.getByRole("heading", { name: `Credit ${m}` })).toBeVisible();
  expect(await balance(page, `Bank ${m}`)).toBe(1_500_000);
  expect(await worth(page, m)).toBe(500_000);

  await page.getByRole("button", { name: "Registrar abono" }).click();
  await dialog(page).getByLabel("Pagaste desde").selectOption({ label: `Bank ${m}` });
  await dialog(page).getByLabel("Pagaste en total").fill("220000");
  await dialog(page).getByLabel("De eso, intereses").fill("20000");
  await expect(dialog(page).getByText(/Después faltarán/)).toContainText(money("800.000"));
  await page.route("**/payments", async (r) => {
    await r.fetch();
    await r.abort();
  }, { times: 1 });
  const save = dialog(page).getByRole("button", { name: "Registrar abono" });
  await save.click();
  await expect(dialog(page).getByRole("alert")).toContainText("No hay conexión");
  await save.click();
  await expect(dialog(page)).toBeHidden();
  await expect(history(page).getByRole("listitem")).toHaveCount(2);
  expect(await balance(page, `Credit ${m}`)).toBe(-800_000);
  expect(await balance(page, `Bank ${m}`)).toBe(1_280_000);
  expect(await worth(page, m)).toBe(480_000);

  await history(page).getByRole("button", { name: /^Quitar el abono/ }).click();
  await expect(history(page).getByRole("listitem")).toHaveCount(1);
  expect(await worth(page, m)).toBe(500_000);
});

test("lends, collects everything and archives", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 500_000);
  const id = await createLoan(page.request, `Alice ${m}`, "lent", 300_000, { account: bank });
  await page.goto("/cuentas");
  await page.getByRole("link", { name: new RegExp(`Alice ${m}`) }).click();
  await expect(page.getByText("Es lo que te deben.")).toBeVisible();
  await page.getByRole("button", { name: "Registrar abono" }).click();
  await dialog(page).getByLabel("Te pagaron en", { exact: true }).selectOption({ label: `Bank ${m}` });
  await dialog(page).getByLabel("Te pagaron en total").fill("300001");
  await dialog(page).getByRole("button", { name: "Registrar abono" }).click();
  await expect(dialog(page).getByRole("alert")).toContainText("Es más de lo que falta");
  await dialog(page).getByLabel("Te pagaron en total").fill("300000");
  await dialog(page).getByRole("button", { name: "Registrar abono" }).click();
  await expect(page.getByText("Está pagado.")).toBeVisible();
  await page.getByRole("button", { name: "Archivar" }).click();
  await expect(page.getByRole("button", { name: "Reactivar" })).toBeVisible();
  expect(await balance(page, `Bank ${m}`)).toBe(500_000);
  await page.goto(`/cuenta?id=${id}`);
  await expect(page.getByRole("button", { name: "Editar" })).toBeHidden();
});

test("uses the movements of the bank instead of counting them twice", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 0);
  await post(page.request, "/imports/reading", {
    file: "statement.pdf",
    readings: [{ account_id: bank, product: null, cutoffs: [], rows: [
      { date: today(), description: `DESEMBOLSO ${m}`, amount: 1_000_000_00 }, { date: today(), description: `CUOTA ${m}`, amount: -120_000_00 },
    ] }],
  });
  await page.goto("/prestamos");
  await page.getByRole("button", { name: "Agregar préstamo" }).click();
  await dialog(page).getByLabel("A quién").fill(`Credit ${m}`);
  await dialog(page).getByLabel("El dinero llegó a").selectOption({ label: `Bank ${m}` });
  await dialog(page).getByLabel("Monto").fill("1000000");
  await dialog(page).getByRole("button", { name: "Guardar préstamo" }).click();
  await expect(dialog(page).getByRole("alert")).toContainText("ya hay un movimiento igual");
  await expect(dialog(page).getByLabel("Es otro movimiento distinto")).toBeVisible();
  await dialog(page).getByLabel("El dinero llegó a").selectOption({ label: "Ya está en mis movimientos" });
  await dialog(page).getByLabel("Buscar el movimiento").fill(m);
  await dialog(page).getByRole("radio", { name: new RegExp(`DESEMBOLSO ${m}`) }).check();
  await dialog(page).getByRole("button", { name: "Guardar préstamo" }).click();
  await expect(page.getByRole("heading", { name: `Credit ${m}` })).toBeVisible();
  expect(await balance(page, `Bank ${m}`)).toBe(880_000);

  await page.getByRole("button", { name: "Registrar abono" }).click();
  await dialog(page).getByLabel("Pagaste desde").selectOption({ label: "Ya está en mis movimientos" });
  await dialog(page).getByLabel("Buscar el movimiento").fill(m);
  await dialog(page).getByRole("radio", { name: new RegExp(`CUOTA ${m}`) }).check();
  await dialog(page).getByRole("button", { name: "Registrar abono" }).click();
  await expect(history(page).getByRole("listitem")).toHaveCount(2);
  expect(await balance(page, `Credit ${m}`)).toBe(-880_000);
  expect(await balance(page, `Bank ${m}`)).toBe(880_000);
});

test("says what is missing when no account has the currency of the loan", { tag: "@server" }, async ({ page }) => {
  const m = unique();
  const id = await createLoan(page.request, `Credit ${m}`, "borrowed", 500_000);
  await page.route("**/api/accounts", async (r) => {
    const accounts: Account[] = await (await r.fetch()).json();
    await r.fulfill({ json: accounts.filter((a) => a.kind === "loan") });
  });
  await page.goto(`/prestamo?id=${id}`);
  await page.getByRole("button", { name: "Registrar abono" }).click();
  await dialog(page).getByLabel("Pagaste en total").fill("100000");
  await dialog(page).getByRole("button", { name: "Registrar abono" }).click();
  await expect(dialog(page).getByText("Elige una cuenta o un movimiento.")).toBeVisible();
  await expect(dialog(page).getByLabel("Pagaste desde")).toHaveAttribute("aria-invalid", "true");
});

test("says how many installments are left, from the payments or as written", async ({ page }) => {
  const m = unique();
  const bank = await createAccount(page.request, `Bank ${m}`, 5_000_000);
  const id = await createLoan(page.request, `Credit ${m}`, "borrowed", 1_000_000);
  await page.goto(`/prestamo?id=${id}`);
  await expect(page.getByText("Escribe el valor de la cuota al editar")).toBeVisible();
  await payLoan(page.request, id, bank, 100_000);
  await page.reload();
  await expect(page.getByText(/^Quedan 9 cuotas/)).toContainText(money("100.000"));
  await expect(page.getByText("Calculado con tus abonos.")).toBeVisible();

  await page.getByRole("button", { name: "Editar" }).click();
  await expect(dialog(page).getByText(/Según tus abonos/)).toContainText(money("100.000"));
  await dialog(page).getByLabel("Cuota de cada mes (opcional)").fill("300000");
  await dialog(page).getByRole("button", { name: "Guardar préstamo" }).click();
  await expect(dialog(page)).toBeHidden();
  await expect(page.getByText(/^Quedan 3 cuotas/)).toContainText(money("300.000"));
  await expect(page.getByText("Calculado con tus abonos.")).toBeHidden();
});
