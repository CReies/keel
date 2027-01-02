import { expect, test, type Page } from "@playwright/test";
import { DEMO_STATEMENT, pdf, actualZip } from "./files.ts";
import { createAccount, unique, balance } from "./data.ts";

const choose = (page: Page, name: string, mimeType: string, buffer: Buffer) =>
  page.getByLabel("Archivos", { exact: true }).setInputFiles({ name, mimeType, buffer });

async function undo(page: Page, createdText: string) {
  const row = page.getByRole("listitem").filter({ hasText: createdText }).first();
  await row.getByRole("button", { name: /^Deshacer la importación/ }).click();
  await row.getByRole("button", { name: "Deshacer importación" }).click();
  await expect(page.getByText("Importación deshecha")).toBeVisible();
}

test("imports a PDF statement, does not repeat it and undoes it", { tag: "@server" }, async ({ page }) => {
  await page.goto("/importar");
  await choose(page, "november.pdf", "application/pdf", pdf(DEMO_STATEMENT));
  await page.getByRole("button", { name: "Crear la cuenta Demo" }).click();
  await expect(page.getByText("Nuevos (3)")).toBeVisible();
  await expect(page.getByText("coincide con el banco")).toBeVisible();
  // The preview saves nothing.
  expect(await balance(page, "Demo")).toBe(0);
  await page.getByRole("button", { name: "Importar 3 movimientos" }).click();
  await expect(page.getByRole("heading", { name: "Entraron 3 movimientos" })).toBeVisible();
  expect(await balance(page, "Demo")).toBe(181_000);
  await page.getByRole("button", { name: "Terminar" }).click();

  await choose(page, "november.pdf", "application/pdf", pdf(DEMO_STATEMENT));
  await page.getByLabel("Demo", { exact: true }).selectOption({ label: "Demo" });
  await expect(page.getByText("Ya estaban (3)")).toBeVisible();
  await page.getByRole("button", { name: "Confirmar" }).click();
  await expect(page.getByRole("heading", { name: "No había movimientos nuevos" })).toBeVisible();
  expect(await balance(page, "Demo")).toBe(181_000);
  await page.getByRole("button", { name: "Terminar" }).click();

  await undo(page, "Creó 3 movimientos");
  expect(await balance(page, "Demo")).toBe(0);
});

test("asks for the PDF password and explains if it does not open", { tag: "@server" }, async ({ page }) => {
  await page.goto("/importar");
  await choose(page, "protected.pdf", "application/pdf", pdf(DEMO_STATEMENT, "123456"));
  await expect(page.getByText("protected.pdf pide contraseña.")).toBeVisible();
  const password = page.getByLabel("Contraseña del PDF");
  await password.fill("000");
  await page.getByRole("button", { name: "Abrir" }).click();
  await expect(page.getByText("No abre con esa contraseña.")).toBeVisible();
  await password.fill("123456");
  await page.getByRole("button", { name: "Abrir" }).click();
  await expect(page.getByRole("heading", { name: "Extractos" })).toBeVisible();
  await page.getByRole("button", { name: "Salir" }).click();
});

test("rejects a file it does not recognize", async ({ page }) => {
  await page.goto("/importar");
  await choose(page, "damaged.pdf", "application/pdf", Buffer.from("this is not a PDF"));
  await expect(page.getByText("Ninguno de esos archivos se reconoce")).toBeVisible();
});

test("tells a statement that no plugin understands from a damaged file", { tag: "@server" }, async ({ page }) => {
  await page.goto("/importar");
  await choose(page, "another-bank.pdf", "application/pdf", pdf(["Banco Inventado", "Movimientos de noviembre"]));
  await expect(page.getByText("another-bank.pdf se abrió bien, pero ningún plugin lo entiende.")).toBeVisible();
  await page.getByRole("link", { name: "Ver los plugins" }).click();
  await expect(page).toHaveURL(/\/plugins$/);
});

test("imports a CSV, skips a row and remembers the columns", async ({ page }) => {
  const m = unique();
  const account = `CSV ${m}`;
  await createAccount(page.request, account, 100_000);
  const csv = (day: number) =>
    Buffer.from(`Fecha ${m};Detalle;Valor\n0${day}/12/2026;Bakery ${m};-12.500,00\n0${day}/12/2026;Bookshop ${m};-30.000,00\n`);
  await page.goto("/importar");
  await choose(page, "bank.csv", "text/csv", csv(1));
  await page.getByLabel("Cuenta", { exact: true }).selectOption({ label: account });
  await expect(page.getByText("Nuevos (2)")).toBeVisible();
  await page.getByRole("listitem").filter({ hasText: `Bookshop ${m}` }).getByRole("button", { name: "Omitir" }).click();
  await page.getByLabel("Guardar estas columnas como").fill(`Bank ${m}`);
  await page.getByRole("button", { name: "Importar 1 movimiento" }).click();
  await expect(page.getByRole("heading", { name: "Entraron 1 movimiento" })).toBeVisible();
  expect(await balance(page, account)).toBe(87_500);
  await page.getByRole("button", { name: "Terminar" }).click();
  await choose(page, "bank.csv", "text/csv", csv(2));
  await expect(page.getByText(`Columnas de la plantilla Bank ${m}.`)).toBeVisible();
});

test("imports the Actual history and undoes it completely", async ({ page }) => {
  const m = unique();
  await page.goto("/importar");
  await choose(page, "actual.zip", "application/zip", actualZip(m));
  await expect(page.getByRole("heading", { name: "Historial de Actual" })).toBeVisible();
  await expect(page.getByRole("region", { name: `One ${m}` })).toBeVisible();
  await expect(page.getByText(`Hardware ${m}`)).toBeVisible();
  await page.getByRole("button", { name: /^Importar \d+ movimientos?$/ }).click();
  await expect(page.getByRole("heading", { name: /^Entraron/ })).toBeVisible();
  expect([await balance(page, `One ${m}`), await balance(page, `Two ${m}`)]).toEqual([250_000, 200_000]);
  await page.getByRole("button", { name: "Terminar" }).click();
  await undo(page, "actual.zip");
  const accounts: { name: string }[] = await (await page.request.get("/api/accounts")).json();
  expect(accounts.filter((c) => c.name.includes(m))).toEqual([]);
});
