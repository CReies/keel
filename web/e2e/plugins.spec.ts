import { expect, test, type Page } from "@playwright/test";
import { addPerson } from "./data.ts";
import { DEMO_STATEMENT, pdf, plugin } from "./files.ts";

const publish = (page: Page, version: string) => page.request.post(`${process.env.KEEL_PLUGIN_LIST}/publish?version=${version}`);
const section = (page: Page, name: string) => page.locator("section").filter({ has: page.getByRole("heading", { name, exact: true }) });
const fromFile = (page: Page, buffer: Buffer) => page.getByLabel("Archivo del plugin").setInputFiles({ name: "bank.keel", mimeType: "application/octet-stream", buffer });

/** What is notified is also there for whoever listens. */
const said = (page: Page, text: string) => page.locator(".toast-title", { hasText: text });

/** The one that all the other tests read with. */
test.afterEach(async ({ page }) => {
  await publish(page, "1.0.0");
  await page.request.delete("/api/plugins/installed/west");
  await page.request.delete("/api/plugins/installed/demo");
  expect((await page.request.post("/api/plugins/file", { data: plugin() })).ok()).toBe(true);
});

test("installs from the official list, updates and removes", async ({ page }) => {
  await page.goto("/ajustes");
  await page.getByRole("link", { name: /^Plugins/ }).click();
  await section(page, "Disponibles").getByRole("button", { name: "Instalar West Bank" }).click();
  const sheet = page.getByRole("dialog");
  await expect(sheet.getByText("Versión 1.0.0, de la lista oficial. Revisado.")).toBeVisible();
  await expect(sheet.getByText("No puede enviarlos: no tiene internet.")).toBeVisible();
  await expect(sheet.getByText("Nadie lo ha revisado.")).toHaveCount(0);
  await sheet.getByRole("button", { name: "Instalar" }).click();
  await expect(page.getByText("West Bank instalado")).toBeVisible();
  const installed = section(page, "Instalados");
  await expect(installed.getByRole("button", { name: /^West Bank/ })).toContainText("Cuenta de ahorros. Versión 1.0.0");
  await expect(page.getByText("Ya tienes todos los de la lista oficial.")).toBeVisible();

  await publish(page, "1.1.0");
  await page.reload();
  await expect(installed.getByText("Hay una versión nueva, la 1.1.0")).toHaveCount(1);
  await installed.getByRole("button", { name: "Actualizar West Bank" }).click();
  await expect(installed.getByRole("button", { name: /^West Bank/ })).toContainText("Versión 1.1.0");

  await installed.getByRole("button", { name: /^West Bank/ }).click();
  await sheet.getByRole("button", { name: "Quitar" }).click();
  await expect(sheet.getByText("Lo que ya importaste se queda.")).toBeVisible();
  await sheet.getByRole("button", { name: "Sí, quitar West Bank" }).click();
  await expect(section(page, "Disponibles").getByText("West Bank")).toBeVisible();
});

test("a plugin of one's own is installed from a file", async ({ page }) => {
  await page.goto("/plugins");
  await fromFile(page, Buffer.from("not a plugin"));
  await expect(said(page, "Ese archivo no es un plugin de Keel o está dañado.")).toBeVisible();
  const mine = { id: "mine", name: "My Bank", author: "Alice", notices: [] };
  await fromFile(page, plugin(mine));
  await expect(said(page, "Ya hay un plugin que lee esos extractos.")).toBeVisible();
  await fromFile(page, plugin({ version: "2.0.0", author: "Alice" }));
  const sheet = page.getByRole("dialog");
  await expect(sheet.getByText("Versión 2.0.0, desde un archivo. Hecho por Alice.")).toBeVisible();
  await expect(sheet.getByText("Nadie lo ha revisado.")).toBeVisible();
  await expect(sheet.getByText("Lee Demo y Tarjeta Demo. Reemplaza la versión 1.0.0 que ya tienes.")).toBeVisible();
  await sheet.getByRole("button", { name: "Reemplazar" }).click();
  await expect(section(page, "Instalados").getByRole("button", { name: /^Demo/ })).toContainText("Versión 2.0.0");
});

test("who already imported from a bank is told to install its plugin", async ({ page }) => {
  await page.goto("/importar");
  const files = page.getByLabel("Archivos", { exact: true });
  await expect(files).toBeVisible();
  const choose = () => files.setInputFiles({ name: "november.pdf", mimeType: "application/pdf", buffer: pdf(DEMO_STATEMENT) });
  await choose();
  await page.getByLabel("Demo", { exact: true }).selectOption({ label: "Cash box" });
  await page.getByRole("button", { name: "Importar 3 movimientos" }).click();
  await page.getByRole("button", { name: "Terminar" }).click();
  await expect(page.getByText("Tus bancos ahora son plugins")).toHaveCount(0);

  await page.request.delete("/api/plugins/installed/demo");
  await page.reload();
  const notice = page.getByRole("region", { name: "Tus bancos ahora son plugins" });
  await expect(notice.getByText("Demo", { exact: true })).toBeVisible();
  await notice.getByRole("button", { name: "Instalar", exact: true }).click();
  await expect(notice).toHaveCount(0);
  await choose();
  // It remembers which account it was.
  await expect(page.getByText("Ya estaban (3)")).toBeVisible();
  await page.getByRole("button", { name: "Salir" }).click();
  const row = page.getByRole("listitem").filter({ hasText: "Creó 3 movimientos" }).first();
  await row.getByRole("button", { name: /^Deshacer la importación/ }).click();
  await row.getByRole("button", { name: "Deshacer importación" }).click();
  await expect(page.getByText("Importación deshecha")).toBeVisible();
});

test("who does not administer Keel cannot install, and knows whom to ask", async ({ page, browser, playwright, baseURL }) => {
  await page.request.delete("/api/plugins/installed/demo");
  const { api } = await addPerson(page.request, playwright, baseURL!);
  const context = await browser.newContext({ baseURL: baseURL!, storageState: { cookies: (await api.storageState()).cookies, origins: [] } });
  const theirs = await context.newPage();
  await theirs.goto("/importar");
  await expect(theirs.getByRole("region", { name: "Instala el plugin de tu banco" })).toContainText("Pídeselo a quien administra este Keel.");
  await theirs.goto("/plugins");
  await expect(theirs.getByRole("heading", { name: "Plugins" })).toHaveCount(0);
  await expect(theirs.getByRole("link", { name: /^Plugins/ })).toHaveCount(0);
  await context.close();
});
