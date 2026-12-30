import { expect, test, type Page } from "@playwright/test";
import { addDays, shortDate, today } from "../src/shared/lib/dates.ts";
import { balance, createAccount, createCard, createExpense, createLoan, unique } from "./data.ts";
import { CARD_STATEMENTS, pdf } from "./files.ts";

const money = (text: string) => new RegExp(`\\$\\s${text.replaceAll(".", "\\.")}(?![\\d.,])`);
const last = (page: Page) => page.getByRole("region", { name: "Último corte" });

test("the reference example is exact, with and without interest", async ({ page }) => {
  const m = unique();
  const plain = await createCard(page.request, `Sin ${m}`, 8_000_000);
  const interest = await createCard(page.request, `Con ${m}`, 8_000_000, { interest: true });
  await page.goto(`/tarjeta?id=${plain}`);
  await expect(last(page)).toContainText(money("1.550.000"));
  await expect(last(page)).toContainText(money("2.350.000"));
  await expect(last(page)).toContainText(shortDate(addDays(today(), 19)));
  await expect(page.getByText(money("5.650.000")).first()).toBeVisible();
  await expect(page.getByRole("listitem").filter({ hasText: "Fridge" })).toContainText("Quedan 2 de 3 cuotas");
  await page.goto(`/tarjeta?id=${interest}`);
  await expect(last(page)).toContainText(money("1.555.631"));
  await expect(last(page).locator("dl > div").filter({ hasText: "Intereses corrientes" })).toContainText(money("5.631"));
});

test("configures a new card and buys in installments", async ({ page }) => {
  const m = unique();
  await createAccount(page.request, `New ${m}`, 0, "COP", false, "card");
  await page.goto("/tarjetas");
  await page.getByRole("link", { name: `New ${m}` }).click();
  await page.getByRole("button", { name: "Configurar tarjeta" }).click();
  const sheet = page.getByRole("dialog");
  await sheet.getByRole("button", { name: "Guardar tarjeta" }).click();
  await expect(sheet.getByText("Escribe el cupo.")).toBeVisible();
  await sheet.getByLabel("Cupo en pesos").fill("2000000");
  await sheet.getByLabel("Últimos 4 dígitos").fill("9876");
  await sheet.getByLabel("Día de corte").fill("15");
  await sheet.getByLabel("Día de pago", { exact: true }).fill("5");
  await sheet.getByRole("button", { name: "Guardar tarjeta" }).click();
  await expect(page.getByText("Tarjeta guardada")).toBeVisible();

  await page.getByRole("button", { name: /^Registrar(?! un)/ }).click();
  await sheet.getByLabel("Monto en pesos").fill("900000");
  await sheet.getByLabel("Cuenta", { exact: true }).selectOption({ label: `New ${m}` });
  await sheet.getByLabel("Cuotas", { exact: true }).fill("3");
  await expect(sheet.getByLabel("Con interés")).toBeChecked();
  await sheet.getByLabel("Descripción").fill(`Bicycle ${m}`);
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("Gasto guardado")).toBeVisible();
  const purchase = page.getByRole("listitem").filter({ hasText: `Bicycle ${m}` });
  await expect(purchase).toContainText("Quedan 3 de 3 cuotas");
  await expect(page.getByText(money("1.100.000")).first()).toBeVisible();

  // It asks for the rate instead of assuming one.
  await expect(page.getByText(/Falta la tasa de compras/).first()).toBeVisible();
  await page.getByRole("button", { name: "Agregar la tasa" }).click();
  await sheet.getByRole("button", { name: "Agregar tasa de compras" }).click();
  await sheet.getByLabel("Tasa de compras 1", { exact: true }).fill("mucho");
  await sheet.getByRole("button", { name: "Guardar tarjeta" }).click();
  await expect(sheet.getByText("Escribe un porcentaje, como 25,5.")).toBeVisible();
  await sheet.getByLabel("Tasa de compras 1", { exact: true }).fill("25,5");
  await sheet.getByRole("button", { name: "Guardar tarjeta" }).click();
  await expect(page.getByText(/Falta la tasa de compras/)).toHaveCount(0);
  await expect(purchase).toContainText("25,5");
});

test("simulates a payment and then records it as a transfer", async ({ page }) => {
  const name = `Simulate ${unique()}`;
  const id = await createCard(page.request, name, 5_000_000);
  await page.goto(`/tarjeta?id=${id}`);
  const simulator = page.getByRole("region", { name: "Simular un pago" });
  await expect(simulator).toHaveCount(1);
  await simulator.getByLabel("Si pago").fill("1000000");
  await expect(simulator).toContainText("Te faltan");
  await expect(simulator).toContainText(money("550.000"));
  await simulator.getByLabel("Si pago").fill("1950000");
  await expect(simulator).toContainText("Cubre el mínimo.");
  await expect(simulator.locator("dl > div").filter({ hasText: "Abona a cuotas futuras" })).toContainText(money("400.000"));
  await expect(simulator).toContainText("terminas 1 corte antes");
  expect(await balance(page, name)).toBe(-2_350_000);

  await page.getByRole("button", { name: "Registrar un pago" }).click();
  const sheet = page.getByRole("dialog");
  await expect(sheet.getByLabel("Monto en pesos")).toHaveValue("1.550.000");
  await sheet.getByLabel("Desde", { exact: true }).selectOption({ label: `Payments ${name}` });
  await expect(sheet.getByLabel("Hacia")).toHaveValue(id);
  await sheet.getByRole("button", { name: "Guardar transferencia" }).click();
  await expect(last(page)).toContainText("El mínimo está pagado.");
  expect(await balance(page, name)).toBe(-800_000);
  expect(await balance(page, `Payments ${name}`)).toBe(5_000_000 - 300_000 - 1_550_000);
});

test("the bank's figures rule and the difference is shown", async ({ page }) => {
  const name = `Actual ${unique()}`;
  const id = await createCard(page.request, name, 5_000_000);
  await page.goto(`/tarjeta?id=${id}`);
  await last(page).getByRole("button", { name: "Escribir los valores del extracto" }).click();
  const sheet = page.getByRole("dialog");
  await sheet.getByLabel("Pago mínimo").fill("1552000");
  await sheet.getByLabel("Pago total").fill("2352000");
  await sheet.getByLabel("Intereses corrientes").fill("2000");
  await sheet.getByRole("button", { name: "Guardar valores" }).click();
  await expect(last(page)).toContainText("Valores del extracto.");
  await expect(last(page)).toContainText(money("1.552.000"));
  await last(page).getByText("Comparar con lo calculado").click();
  await expect(last(page).locator("dl > div").filter({ hasText: /^Mínimo/ })).toContainText(/\+\$\s2\.000/);
  await last(page).getByRole("button", { name: /^Registrar .* de intereses y cargos$/ }).click();
  await expect(page.getByText("Intereses y cargos registrados")).toBeVisible();
  await expect(last(page).getByRole("button", { name: /de intereses y cargos$/ })).toHaveCount(0);
  expect(await balance(page, name)).toBe(-2_352_000);
  await last(page).getByRole("button", { name: "Quitarlos" }).click();
  await expect(last(page)).toContainText("Calculado por Keel.");
});

test("shows the limit of each card and of all of them", async ({ page }) => {
  const name = `Limit ${unique()}`;
  await createCard(page.request, name, 3_000_000);
  await page.goto("/cuentas");
  await page.getByRole("link", { name: "Ver cupos" }).first().click();
  await expect(page).toHaveURL(/\/tarjetas$/);
  const row = page.getByRole("listitem").filter({ hasText: name });
  await expect(row).toContainText(money("650.000"));
  await expect(row).toContainText(/Queda el 22\s%/);
  await expect(row).toContainText(money("1.550.000"));
  const cards: { status: { available: number } | null }[] = await (await page.request.get("/api/cards")).json();
  const total = cards.reduce((a, c) => a + (c.status?.available ?? 0), 0) / 100;
  await expect(page.locator(".grand-total").first()).toContainText(total.toLocaleString("es-CO"));
  await expect(page.getByText(/^De lo usado, debes pagar|Hay un pago vencido/)).toBeVisible();
});

test("a refund goes to the purchase it returns", async ({ page }) => {
  const name = `Return ${unique()}`;
  const id = await createCard(page.request, name, 5_000_000);
  await page.goto(`/tarjeta?id=${id}`);
  await page.getByRole("button", { name: /^Registrar(?! un)/ }).click();
  const sheet = page.getByRole("dialog");
  await sheet.getByLabel("Monto en pesos").fill("800000");
  await sheet.getByLabel("Cuenta", { exact: true }).selectOption({ label: name });
  await sheet.getByText("Más detalles").click();
  await sheet.getByLabel("Es una devolución").check();
  const target = sheet.getByLabel("Compra que devuelves");
  await target.selectOption((await target.locator("option").filter({ hasText: "Fridge" }).getAttribute("value"))!);
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("Gasto guardado")).toBeVisible();
  await expect(page.getByRole("region", { name: "Compras a cuotas" }).getByRole("listitem").filter({ hasText: "Fridge" })).toContainText(money("400.000"));
  expect(await balance(page, name)).toBe(-1_550_000);
});

test("imports the rows of card statements once and undoes them", { tag: "@server" }, async ({ page }) => {
  const files = CARD_STATEMENTS.map((lines, i) => ({ name: `card-${i}.pdf`, mimeType: "application/pdf", buffer: pdf(lines) }));
  const choose = () => page.getByLabel("Archivos", { exact: true }).setInputFiles(files);
  await page.goto("/importar");
  await choose();
  await page.getByRole("button", { name: "Crear la cuenta Tarjeta Demo" }).click();
  await expect(page.getByText("Nuevos (7)")).toBeVisible();
  await expect(page.getByText("Los 2 saldos coinciden con el banco.")).toBeVisible();
  await page.getByRole("button", { name: "Importar 7 movimientos" }).click();
  await expect(page.getByRole("heading", { name: "Entraron 7 movimientos" })).toBeVisible();
  expect(await balance(page, "Tarjeta Demo")).toBe(-80_900);

  await page.getByRole("link", { name: "Tarjeta Demo" }).click();
  await expect(page.getByRole("heading", { name: /Tarjeta Demo 2222/ })).toBeVisible();
  await expect(page.getByText(money("2.919.100")).first()).toBeVisible();
  await expect(page.getByRole("region", { name: "Cortes anteriores" })).toContainText(money("50.900"));
  await expect(page.getByRole("region", { name: "Compras a cuotas" }).getByRole("listitem").filter({ hasText: "FURNITURE" })).toHaveCount(1);

  await page.goto("/importar");
  await choose();
  await page.getByLabel("Tarjeta Demo", { exact: true }).selectOption({ label: "Tarjeta Demo" });
  await expect(page.getByText("Ya estaban (7)")).toBeVisible();
  await page.getByRole("button", { name: "Confirmar" }).click();
  await expect(page.getByRole("heading", { name: "No había movimientos nuevos" })).toBeVisible();
  expect(await balance(page, "Tarjeta Demo")).toBe(-80_900);
  await page.getByRole("button", { name: "Terminar" }).click();

  const row = page.getByRole("listitem").filter({ hasText: "Creó 7 movimientos" }).first();
  await row.getByRole("button", { name: /^Deshacer la importación/ }).click();
  await row.getByRole("button", { name: "Deshacer importación" }).click();
  await expect(page.getByText("Importación deshecha")).toBeVisible();
  expect(await balance(page, "Tarjeta Demo")).toBe(0);
});

test("editing a purchase keeps its installments", async ({ page }) => {
  const m = unique();
  const id = await createAccount(page.request, `Editable ${m}`, 0, "COP", false, "card");
  await createExpense(page.request, id, 120_000, `Lamp ${m}`, {
    card: { nature: "purchase", installments: 6, with_interest: false, annual_rate: null, target_id: null },
  });
  await page.goto(`/movimientos?account_id=${id}`);
  await page.getByRole("button", { name: new RegExp(`Lamp ${m}`) }).first().click();
  const sheet = page.getByRole("dialog");
  await expect(sheet.getByLabel("Cuotas", { exact: true })).toHaveValue("6");
  await expect(sheet.getByLabel("Con interés")).not.toBeChecked();
  await sheet.getByLabel("Descripción").fill(`Blue lamp ${m}`);
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("Gasto guardado")).toBeVisible();
  const list = await (await page.request.get(`/api/transactions?account_id=${id}&kind=expense`)).json();
  expect(list.transactions[0]).toMatchObject({ description: `Blue lamp ${m}`, card: { installments: 6, with_interest: false } });
});

test("an amount that cannot be read is said instead of saved as zero", async ({ page }) => {
  const name = `Huge ${unique()}`;
  const id = await createCard(page.request, name, 5_000_000);
  const huge = "9".repeat(20);
  const sheet = page.getByRole("dialog");
  await page.goto(`/tarjeta?id=${id}`);
  await last(page).getByRole("button", { name: "Escribir los valores del extracto" }).click();
  await sheet.getByLabel("Pago mínimo").fill("1552000");
  await sheet.getByLabel("Pago total").fill("2352000");
  await sheet.getByLabel("Intereses corrientes").fill(huge);
  await sheet.getByLabel("Intereses de mora").fill(huge);
  await sheet.getByRole("button", { name: "Guardar valores" }).click();
  await expect(sheet.getByText("Ese monto no se puede leer.")).toHaveCount(2);
  await sheet.getByLabel("Intereses de mora").fill("");
  await sheet.getByLabel("Intereses corrientes").fill("2000");
  await sheet.getByRole("button", { name: "Guardar valores" }).click();
  await expect(last(page)).toContainText("Valores del extracto.");

  await page.getByRole("button", { name: "Configurar" }).click();
  await sheet.getByLabel("Cuota de manejo mensual").fill(huge);
  await sheet.getByRole("button", { name: "Guardar tarjeta" }).click();
  await expect(sheet.getByText("Ese monto no se puede leer.")).toBeVisible();
  await sheet.getByLabel("Cuota de manejo mensual").fill("");
  await sheet.getByRole("button", { name: "Guardar tarjeta" }).click();
  await expect(page.getByText("Tarjeta guardada")).toBeVisible();
});

test("one screen says what is left of the purchases in installments and the loans", async ({ page }) => {
  const m = unique();
  const card = `Visa ${m}`;
  await createCard(page.request, card, 5_000_000);
  await createLoan(page.request, `Credit ${m}`, "borrowed", 1_000_000, { installment: 250_000 });
  await page.goto("/tarjetas");
  await page.getByRole("link", { name: "Ver compras a cuotas" }).click();
  await expect(page.getByRole("heading", { name: "Cuotas", exact: true })).toBeVisible();
  const fridge = page.getByRole("region", { name: "Compras con tarjeta" }).getByRole("listitem").filter({ hasText: card }).filter({ hasText: "Fridge" });
  await expect(fridge).toContainText("Quedan 2 de 3 cuotas");
  await expect(fridge).toContainText(money("400.000"));
  await expect(fridge).toContainText("sin intereses");
  const loan = page.getByRole("region", { name: "Préstamos" }).getByRole("listitem").filter({ hasText: `Credit ${m}` });
  await expect(loan).toContainText("Quedan 4 cuotas");
  await expect(loan).toContainText(money("250.000"));
  await fridge.getByRole("link", { name: card }).click();
  await expect(page.getByRole("region", { name: "Compras a cuotas" })).toContainText("Fridge");
  await expect(page.getByRole("region", { name: "Compras a 1 cuota por pagar" })).not.toContainText("Fridge");
});
