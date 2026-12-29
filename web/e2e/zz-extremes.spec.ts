import { expect, test } from "@playwright/test";
import { addDays, today } from "../src/shared/lib/dates.ts";
import { configureCard, createAccount, post, createCdt, createExpense, createGoal, createLoan, createSchedule, createStock, payLoan, setBudget } from "./data.ts";

/** Awkward but possible data. Runs last because it clutters the lists. */
let long = "";
let card = "";
let schedule = "";
let cdt = "";
let stock = "";
let goal = "";
let loan = "";
test.beforeAll(async ({ request: api }, info) => {
  await post(api, "/users", { name: `INTERNATIONALIZATIONOFECONOMIES-${info.project.name}` });
  long = await createAccount(api, `International Savings and Loans Cooperative ${info.project.name}`, 90_071_992_547);
  await createAccount(api, `Q${info.project.name[1]}`, -12);
  card = await createAccount(api, `International Cooperative credit card ${info.project.name}`, 0, "COP", false, "card");
  await configureCard(api, card, 90_071_992_547);
  await createExpense(api, card, 89_123_456_789.25, "PAGO*INTERNATIONALELECTRONICCOMMERCE-REFERENCE-0098123400012345", {
    card: { nature: "purchase", installments: 120, with_interest: true, annual_rate: "28.7775", target_id: null },
  });
  schedule = await createSchedule(api, card, "International yearly membership with every single benefit 家具", 89_123_456_789.25, { subscription: true });
  cdt = await createCdt(api, `Southwestern Financing Company ${info.project.name}`, "CDT INTERNATIONALIZATIONOFECONOMIES for 5,400 days 家具", 89_123_456_789.25, addDays(today(), -400), addDays(today(), 5000), "monthly");
  stock = await createStock(api, `International investment platform ${info.project.name}`, "INTERNATIONALINVESTMENTTRUSTHOLDINGS preferred series", "9999999.12345678", 1_234_567_890.25, "USD");
  await createSchedule(api, long, "PAGO*INTERNATIONALELECTRONICCOMMERCE-REFERENCE-0098123400", 45_678_901_234.5);
  await createExpense(api, long, 1, "PAGO*INTERNATIONALELECTRONICCOMMERCE-REFERENCE-0098123400012345", { tags: ["a trip to the coast with everyone", "refundable"] });
  await createExpense(api, long, 98_765_432.25, "Online 家具 🪑 purchase with delivery, assembly, extended warranty and full insurance", { category_id: "suscripciones-y-celular" });
  await createExpense(api, long, 5, "", {});
  goal = await createGoal(api, "House INTERNATIONALIZATIONOFECONOMIES near the sea 家具", 89_999_999_999.25, { [long]: "33.3333" }, addDays(today(), 9000));
  await createGoal(api, "Tiny goal", 0.01, { [long]: 1_234_567_890.25 });
  await setBudget(api, "suscripciones-y-celular", 1);
  await setBudget(api, "compras", 89_999_999_999.25);
  loan = await createLoan(api, "Cooperative INTERNATIONALIZATIONOFECONOMIES South 家具", "borrowed", 40_000_000_000.25, { account: long, annual: "28,7775", due: addDays(today(), 5000) });
  await payLoan(api, loan, long, 12_345_678_901.25, 1_234_567_890.25);
});

const SIZES = [
  ["mobile", 320, 568], ["mobile", 390, 844], ["mobile", 812, 375], ["mobile", 1000, 700],
  ["desktop", 1024, 700], ["desktop", 1920, 1080],
] as const;

for (const [project, width, height] of SIZES) {
  test(`withstands long names and huge amounts at ${width} × ${height}`, async ({ page }, info) => {
    test.skip(info.project.name !== project, `A ${project} size`);
    // It goes through every page.
    test.slow();
    await page.setViewportSize({ width, height });
    for (const [path, name] of [["/", ""], ["/movimientos", "transactions"], ["/cuentas", "accounts"], [`/cuenta?id=${long}`, "account"], ["/tarjetas", "cards"], [`/tarjeta?id=${card}`, "card"], ["/programados", "schedules"], [`/programado?id=${schedule}`, "schedule"], ["/calendario", "calendar"], ["/inversiones", "investments"], [`/cdt?id=${cdt}`, "cdt"], [`/activo?id=${stock}`, "asset"], ["/objetivos", "goals"], [`/objetivo?id=${goal}`, "goal"], ["/presupuestos", "budgets"], ["/prestamos", "loans"], ["/cuotas", "installments"], [`/prestamo?id=${loan}`, "loan"], ["/ajustes", "settings"], ["/mi-cuenta", "my-account"], ["/apariencia", "appearance"], ["/finanzas", "categories"], ["/asistente", "banker-settings"], ["/datos", "data"], ["/plugins", "plugins"], ["/sistema", "system"], ["/usuarios", "users"], ["/importar", "import"]] as const) {
      await page.goto(path);
      await page.waitForLoadState("networkidle");
      await page.screenshot({ path: `screenshots/extreme-${width}-${name}.png` });
      const overflow = await page.evaluate((a) => document.documentElement.scrollWidth - a, width);
      expect.soft(overflow, `${path} at ${width}`).toBeLessThanOrEqual(0);
    }
    await page.goto(`/cdt?id=${cdt}`);
    await page.getByRole("button", { name: "Eliminar", exact: true }).click();
    await expect(page.getByRole("button", { name: /^Sí, eliminar/ })).toBeVisible();
    expect.soft(await page.evaluate((a) => document.documentElement.scrollWidth - a, width), `deleting at ${width}`).toBeLessThanOrEqual(0);
    await page.goto("/");
    await page.getByRole("button", { name: /^Registrar/ }).click();
    await page.waitForTimeout(450);
    await page.screenshot({ path: `screenshots/extreme-${width}-record.png` });
    await expect(page.getByRole("button", { name: "Guardar gasto" })).toBeInViewport();
  });
}
