import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page, type TestInfo } from "@playwright/test";
import { addDays, monthOffset, today } from "../src/shared/lib/dates.ts";
import { newId } from "../src/shared/lib/id.ts";
import { THEMES } from "../src/features/appearance/model/themes.ts";
import { createAccount, createCard, createCdt, createGoal, createLoan, createSchedule, createStock, payLoan, post, put, setBudget } from "./data.ts";
import { DEMO_STATEMENT, pdf } from "./files.ts";

const lookOf = (info: TestInfo) => info.config.metadata.look as string;
const folderOf = (info: TestInfo) => (lookOf(info) === THEMES[0].id ? "screenshots" : `screenshots/${lookOf(info)}`);

async function prepare(page: Page, info: TestInfo, theme: string) {
  await page.addInitScript((t) => localStorage.setItem("keel-theme", t), theme);
  const look = lookOf(info);
  if (look !== THEMES[0].id) {
    expect((await page.request.put("/api/look", { data: { changes: [{ key: "active", value: { theme: look }, ago: 0 }] } })).ok()).toBe(true);
    await page.goto("/");
    await expect(page.locator(`:root[data-look="${look}"]`)).toBeAttached();
  }
  return async (name: string) => {
    // Neón also greets when it opens.
    await page.waitForTimeout(look === "neon" ? 900 : 450);
    await page.screenshot({ path: `${folderOf(info)}/${info.project.name}-${theme}-${name}.png` });
    const width = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(width, `${name} overflows`).toBe(0);
    const r = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"]).analyze();
    expect(r.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`), name).toEqual([]);
  };
}

for (const theme of ["light", "dark"] as const) {
  test(`menu in ${theme} theme: accessible and without overflow`, async ({ page }, info) => {
    const check = await prepare(page, info, theme);
    for (const [path, name, text] of [["/", "dashboard", "Tengo en cuentas"], ["/movimientos", "transactions", "Lunch"], ["/cuentas", "accounts", "North Bank"], ["/ajustes", "settings", "Apariencia"]] as const) {
      await page.goto(path);
      await expect(page.getByText(text).first()).toBeVisible();
      await check(name);
    }
    await page.goto("/");
    await page.getByText("Torta", { exact: true }).first().click();
    await page.locator(".pie").first().scrollIntoViewIfNeeded();
    await check("pie");
  });

  test(`settings in ${theme} theme: accessible and without overflow`, async ({ page }, info) => {
    const check = await prepare(page, info, theme);
    await page.request.post("/api/users", { data: { name: `sam-${theme}` } });
    for (const [path, name, text] of [["/mi-cuenta", "account", "Esta sesión"], ["/apariencia", "appearance", "Ocultar los montos"], ["/finanzas", "categories", "Mascotas"], ["/asistente", "banker", "Proveedor"], ["/datos", "data", "Copiar ahora"], ["/plugins", "plugins", "Disponibles"], ["/sistema", "system", "Versión"], ["/usuarios", "users", `sam-${theme}`]] as const) {
      await page.goto(path);
      await expect(page.locator(".setting").getByText(text).first()).toBeVisible();
      await check(`settings-${name}`);
    }
    await page.getByRole("button", { name: `sam-${theme}` }).click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await check("settings-user");
    await page.getByRole("button", { name: "Dar un código nuevo" }).click();
    await expect(page.locator(".invitation-code")).toHaveText(/^[0-9a-f]{10}$/);
    await check("settings-code");
    await page.goto("/mi-cuenta");
    await page.getByRole("button", { name: "Cambiar la contraseña" }).click();
    await expect(page.getByLabel("Contraseña actual", { exact: true })).toBeVisible();
    await check("settings-password");
  });

  test(`cards in ${theme} theme: accessible and without overflow`, async ({ page }, info) => {
    const check = await prepare(page, info, theme);
    const name = `Visa ${theme}`;
    const id = await createCard(page.request, name, theme === "light" ? 8_000_000 : 3_000_000, { interest: theme === "dark" });
    await createAccount(page.request, `New card ${theme}`, -120_000, "COP", false, "card");
    await page.goto("/tarjetas");
    await expect(page.getByRole("heading", { name: /^Cupo disponible/ })).toBeVisible();
    await expect(page.getByRole("link", { name, exact: true })).toBeVisible();
    await check("cards");
    await page.goto(`/tarjeta?id=${id}`);
    await page.getByLabel("Si pago").fill("2000000");
    await expect(page.getByText("Deuda después del pago")).toBeVisible();
    await page.getByText(/^Los cortes siguientes/).click();
    await check("card");
    await page.screenshot({ path: `${folderOf(info)}/${info.project.name}-${theme}-card-full.png`, fullPage: true });
    await page.getByRole("button", { name: "Configurar", exact: true }).click();
    await page.getByText("Reglas del banco").click();
    await check("card-settings");
  });

  test(`schedules in ${theme} theme: accessible and without overflow`, async ({ page }, info) => {
    const check = await prepare(page, info, theme);
    const account = await createAccount(page.request, `Fixed costs ${theme}`, 3_000_000);
    const id = await createSchedule(page.request, account, `Series ${theme}`, 38_900, { automatic: true, subscription: true });
    const r = await page.request.put(`/api/schedules/${id}/price`, { data: { version: 1, from: addDays(today(), 1), amount: 44_900_00 } });
    expect(r.ok()).toBe(true);
    await createSchedule(page.request, account, `Rent ${theme}`, 1_450_000);
    await createSchedule(page.request, account, `Insurance ${theme}`, 210_000, { start: addDays(today(), 6) });
    await createSchedule(page.request, account, `Payroll ${theme}`, 4_300_000, { start: addDays(today(), 7), kind: "income" });
    for (const [path, name, text] of [["/programados", "schedules", "Por confirmar"], [`/programado?id=${id}`, "schedule", "Historial"], ["/calendario", "calendar", "Por pagar"], ["/", "soon", "Debo pagar pronto"]] as const) {
      await page.goto(path);
      await expect(page.getByText(text).first()).toBeVisible();
      await page.waitForLoadState("networkidle");
      await check(name);
      await page.screenshot({ path: `${folderOf(info)}/${info.project.name}-${theme}-${name}-full.png`, fullPage: true });
    }
    await page.goto("/programados");
    await page.getByRole("button", { name: "Programar", exact: true }).click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await check("schedule-new");
  });

  test(`investments in ${theme} theme: accessible and without overflow`, async ({ page }, info) => {
    const check = await prepare(page, info, theme);
    const cdt = await createCdt(page.request, `East Bank ${theme}`, `CDT 6 meses ${theme}`, 3_000_000, addDays(today(), -100), addDays(today(), 80), "monthly");
    const stock = await createStock(page.request, `Broker ${theme}`, `Valley Power ${theme}`, "120", 1_380_000);
    const dollars = await createStock(page.request, `Foreign exchange ${theme}`, `Global index ${theme}`, "2.5", 1_050, "USD");
    for (const [asset, price] of [[stock, "13250"], [dollars, "431.27"]] as const) {
      expect((await page.request.put(`/api/assets/${asset}/prices`, { data: { date: today(), price } })).ok()).toBe(true);
    }
    for (const [path, name, text] of [["/inversiones", "investments", "Efectivo sin invertir"], [`/cdt?id=${cdt}`, "cdt", "Condiciones"], [`/activo?id=${dollars}`, "asset", "Operaciones"], ["/", "worth", "Patrimonio"]] as const) {
      await page.goto(path);
      await expect(page.getByText(text).first()).toBeVisible();
      await page.waitForLoadState("networkidle");
      await check(name);
      await page.screenshot({ path: `${folderOf(info)}/${info.project.name}-${theme}-${name}-full.png`, fullPage: true });
    }
    await page.goto("/inversiones");
    await page.getByRole("button", { name: "Agregar CDT" }).click();
    await check("cdt-new");
    await page.getByRole("button", { name: "Cerrar" }).click();
    await page.getByRole("button", { name: "Buscar fondo" }).click();
    await page.getByLabel("Buscar el fondo").fill("metals");
    await expect(page.getByText(/Participación 401/)).toBeVisible();
    await check("fund-new");
  });

  test(`goals, budgets and loans in ${theme} theme: accessible and without overflow`, async ({ page }, info) => {
    const check = await prepare(page, info, theme);
    const savings = await createAccount(page.request, `Savings ${theme}`, 4_800_000);
    const goal = await createGoal(page.request, `Trip ${theme}`, 3_600_000, { [savings]: "25" }, monthOffset(today(), 7));
    await createGoal(page.request, `Computer ${theme}`, 2_000_000, { [savings]: 2_000_000 });
    await setBudget(page.request, "cotidianos", 900_000);
    await setBudget(page.request, "mercado", 300_000);
    await setBudget(page.request, "salud", 120_000);
    const loan = await createLoan(page.request, `Credit ${theme}`, "borrowed", 1_500_000, { account: savings, annual: "21,5", due: addDays(today(), 200) });
    await payLoan(page.request, loan, savings, 280_000, 25_000);
    await createLoan(page.request, `Alice ${theme}`, "lent", 350_000, { due: addDays(today(), -2) });
    for (const [path, name, text] of [["/objetivos", "goals", "Sin objetivo"], [`/objetivo?id=${goal}`, "goal", "Dónde está"], ["/presupuestos", "budgets", "Has gastado"], ["/prestamos", "loans", "Debía terminar"], [`/prestamo?id=${loan}`, "loan", "Tasa E.A."], ["/", "plans", "Ahorrado para objetivos"]] as const) {
      await page.goto(path);
      await expect(page.getByText(text).first()).toBeVisible();
      await page.waitForLoadState("networkidle");
      await check(name);
      await page.screenshot({ path: `${folderOf(info)}/${info.project.name}-${theme}-${name}-full.png`, fullPage: true });
    }
    const bank = await createAccount(page.request, `Reserve ${theme}`, 9_000_000);
    const fund = newId();
    await post(page.request, "/goals", { id: fund, name: `Fund ${theme}`, currency: "COP", kind: "emergency", target: 12_000_000_00, months: 6, deadline: null, milestones: [1, 3] });
    await put(page.request, `/goals/${fund}/shares`, { version: 1, shares: [{ account_id: bank, share: { by: "amount", amount: 4_500_000_00 } }] });
    await createCard(page.request, `Visa plans ${theme}`, 5_000_000, { interest: true });
    for (const [path, name, text] of [[`/objetivo?id=${fund}`, "fund", "Próxima etapa"], ["/cuotas", "installments", "Compras con tarjeta"]] as const) {
      await page.goto(path);
      await expect(page.getByText(text).first()).toBeVisible();
      await check(name);
      await page.screenshot({ path: `${folderOf(info)}/${info.project.name}-${theme}-${name}-full.png`, fullPage: true });
    }
    await page.goto(`/objetivo?id=${fund}`);
    await page.getByRole("button", { name: "Editar" }).click();
    await expect(page.getByLabel("3 meses", { exact: true })).toBeChecked();
    await check("fund-edit");
    await page.request.delete(`/api/goals/${fund}?version=2`);
    const sheets = [["/objetivos", "Agregar objetivo", "goal-new"], [`/objetivo?id=${goal}`, "Cambiar el reparto", "goal-shares"], [`/objetivo?id=${goal}`, "Terminar", "goal-close"], ["/presupuestos", "Agregar presupuesto", "budget-new"], ["/prestamos", "Agregar préstamo", "loan-new"], [`/prestamo?id=${loan}`, "Registrar abono", "loan-payment"]] as const;
    for (const [path, button, name] of sheets) {
      await page.goto(path);
      await page.getByRole("button", { name: button, exact: true }).click();
      await expect(page.getByRole("dialog")).toBeVisible();
      if (name === "loan-payment") {
        await page.getByLabel("Pagaste desde").selectOption({ label: "Ya está en mis movimientos" });
        await expect(page.getByRole("radio").first()).toBeVisible();
      }
      await check(name);
    }
  });

  test(`reconcile, import and record in ${theme} theme: accessible and without overflow`, async ({ page }, info) => {
    const check = await prepare(page, info, theme);
    await page.goto("/cuentas");
    await page.getByRole("link", { name: /North Bank/ }).click();
    await page.getByLabel("¿Cuánto dice el banco?").fill("9000000");
    await expect(page.getByRole("button", { name: "Ajustar la diferencia" })).toBeVisible();
    await check("account");
    await page.goto("/importar");
    await expect(page.getByLabel("Archivos", { exact: true })).toBeVisible();
    await check("import");
    await page.getByLabel("Archivos", { exact: true }).setInputFiles({ name: "november.pdf", mimeType: "application/pdf", buffer: pdf(DEMO_STATEMENT) });
    await page.getByLabel("Demo", { exact: true }).selectOption({ label: "Cash box" });
    await expect(page.getByText("Nuevos (3)")).toBeVisible();
    await check("import-review");
    await page.goto("/");
    await page.getByRole("button", { name: /^Registrar/ }).click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await check("record");
  });
}
