import { expect, test, type Page } from "@playwright/test";
import { broker, brokerStatement, pdf } from "./files.ts";
import { createStock, unique } from "./data.ts";

const SITE = "prices.example.com";
const publish = (page: Page, query: string) => page.request.post(`${process.env.KEEL_PLUGIN_LIST}/publish?${query}`);
const dialog = (page: Page) => page.getByRole("dialog");
const section = (page: Page, name: string) => page.locator("section").filter({ has: page.getByRole("heading", { name, exact: true }) });
const install = async (page: Page) => expect((await page.request.post(`/api/plugins/file?sites=${SITE}`, { data: broker() })).ok()).toBe(true);
const saveKey = (page: Page, key: string) => page.request.put("/api/plugins/installed/demo-broker/key", { data: { key } });
const amount = (text: string) => new RegExp(`${text.replaceAll(".", "\\.")}(?!\\d|[.,]\\d)`);

test.afterEach(async ({ page }) => {
  await publish(page, "version=1.0.0");
  await page.request.delete("/api/plugins/installed/demo-broker");
});

test("shows the sites it asks before installing it, and keeps its key", async ({ page }) => {
  await page.goto("/plugins");
  await page.getByLabel("Archivo del plugin").setInputFiles({ name: "broker.keel", mimeType: "application/octet-stream", buffer: broker() });
  const sheet = dialog(page);
  await expect(sheet.getByText(`Keel pedirá precios a ${SITE}.`)).toContainText("nunca cuánto tienes");
  await expect(sheet.getByText("Lee Demo Broker. Trae precios de códigos como DEMO.")).toBeVisible();
  await sheet.getByRole("button", { name: "Instalar" }).click();
  const row = section(page, "Instalados").getByRole("button", { name: /^Demo Broker/ });
  await expect(row).toContainText("Falta su clave");
  await row.click();
  const key = sheet.getByLabel("API token");
  await expect(key).toHaveAttribute("type", "password");
  await key.fill("made-up-token");
  await sheet.getByRole("button", { name: "Guardar la clave" }).click();
  await expect(sheet.getByText("API token: guardada y cifrada.")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(row).not.toContainText("Falta su clave");
});

test("asks again when a new version wants another site", async ({ page }) => {
  await publish(page, `version=1.0.0&sites=${SITE}`);
  await page.goto("/plugins");
  const sheet = dialog(page);
  await section(page, "Disponibles").getByRole("button", { name: "Instalar Demo Broker" }).click();
  await expect(sheet.getByText(`Keel pedirá precios a ${SITE}.`)).toBeVisible();
  await sheet.getByRole("button", { name: "Instalar" }).click();
  const installed = section(page, "Instalados");
  await expect(installed.getByRole("button", { name: /^Demo Broker/ })).toContainText("Versión 1.0.0");

  await publish(page, `version=1.1.0&sites=${SITE},other.example.com`);
  await page.reload();
  await installed.getByRole("button", { name: "Actualizar Demo Broker" }).click();
  await expect(sheet.getByText("Esta versión también pregunta a other.example.com.")).toBeVisible();
  await sheet.getByRole("button", { name: "Actualizar" }).click();
  await expect(installed.getByRole("button", { name: /^Demo Broker/ })).toContainText("Versión 1.1.0");
});

test("the price of a stock arrives by itself, once its code is tried", async ({ page }) => {
  await install(page);
  const m = unique();
  const id = await createStock(page.request, `Broker ${m}`, `Shares ${m}`, "10", 100, "USD");
  await page.goto(`/activo?id=${id}`);
  await page.getByRole("button", { name: "Editar" }).click();
  const sheet = dialog(page);
  await sheet.getByLabel("Precio").selectOption({ label: "Lo trae Demo Broker" });
  await sheet.getByRole("button", { name: "Guardar" }).click();
  await expect(sheet.getByText("Escribe el código.")).toBeVisible();
  await sheet.getByLabel("Código").fill("DEMO");
  await sheet.getByRole("button", { name: "Probar el código" }).click();
  await expect(sheet.getByText("A ese plugin le falta su clave.")).toBeVisible();
  await saveKey(page, "made-up-token");
  await sheet.getByRole("button", { name: "Probar el código" }).click();
  await expect(sheet.getByText("Cada unidad vale")).toContainText("12,25");
  await sheet.getByLabel("Código").fill("OTHER");
  await expect(sheet.getByText("Cada unidad vale")).toHaveCount(0);
  await sheet.getByRole("button", { name: "Probar el código" }).click();
  await expect(sheet.getByText("Esa fuente no tiene un precio reciente")).toBeVisible();
  await sheet.getByLabel("Código").fill("DEMO");
  await sheet.getByRole("button", { name: "Guardar" }).click();
  await expect(page.locator(".grand-total")).toHaveText(amount("122,50"));
  await expect(page.getByText("publicado el")).toBeVisible();
});

test("imports the statement of a platform, does not repeat it and undoes it", async ({ page }) => {
  await install(page);
  await page.goto("/importar");
  const choose = (units?: string) => page.getByLabel("Archivos", { exact: true }).setInputFiles({ name: "broker.pdf", mimeType: "application/pdf", buffer: pdf(brokerStatement(units)) });
  await choose();
  await expect(page.getByText("Operaciones nuevas (2)")).toBeVisible();
  await page.getByLabel("Nombre de la cuenta").fill("My broker");
  await expect(page.getByText("Las unidades coinciden con la plataforma.")).toBeVisible();
  await expect(page.getByText("coincide con la plataforma.")).toBeVisible();
  // The preview saves nothing.
  expect((await (await page.request.get("/api/accounts")).json()).some((a: { name: string }) => a.name === "My broker")).toBe(false);
  await page.getByRole("button", { name: "Importar 3 movimientos" }).click();
  await expect(page.getByRole("heading", { name: "Entraron 3 movimientos" })).toBeVisible();
  await page.getByRole("link", { name: "My broker" }).click();
  await expect(page.getByRole("link", { name: "Demo Corp" })).toBeVisible();

  // The same one, with other units at the end.
  await page.goto("/importar");
  await choose("36");
  await expect(page.getByText("Operaciones que ya estaban (2)")).toBeVisible();
  await expect(page.getByLabel("Cuenta de inversión")).toHaveValue(/.{10}/);
  await expect(page.getByText("la plataforma dice 36 unidades y Keel, 35 unidades.")).toBeVisible();
  await page.getByRole("button", { name: "Salir" }).click();
  const row = page.getByRole("listitem").filter({ hasText: "Creó 1 movimiento y 2 operaciones" }).first();
  await row.getByRole("button", { name: /^Deshacer la importación/ }).click();
  await row.getByRole("button", { name: "Deshacer importación" }).click();
  await expect(page.getByText("Importación deshecha")).toBeVisible();
  expect((await (await page.request.get("/api/accounts")).json()).some((a: { name: string }) => a.name === "My broker")).toBe(false);
});
