import { expect, test, type BrowserContext, type Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { today } from "../src/shared/lib/dates.ts";
import { createAccount, createExpense, balance, post, put, unique } from "./data.ts";

test.use({ serviceWorkers: "allow" });

interface Tx { id: string; version: number; description: string; note: string; entries: { amount: number }[] }

/** What Keel has, asked from outside the browser: it never goes offline. */
const inKeel = async (page: Page, text: string): Promise<Tx[]> => (await (await page.request.get(`/api/transactions?text=${encodeURIComponent(text)}`)).json()).transactions;

/** Opens Keel and waits until it can open without a connection, with its data. */
async function install(page: Page) {
  await page.goto("/");
  await expect(page.getByText("North Bank").first()).toBeVisible();
  await page.evaluate(() => navigator.serviceWorker.ready);
  await expect.poll(() => kept(page, "recent"), { timeout: 20_000 }).toBe(true);
}

/** In the databases of any person, which are apart. */
const kept = (page: Page, key: string) =>
  page.evaluate(
    async (k) => {
      const names = (await indexedDB.databases()).map((d) => d.name!).filter((n) => n.startsWith("keel-"));
      const found = names.map((name) => new Promise<boolean>((resolve) => {
        const open = indexedDB.open(name);
        open.onsuccess = () => {
          const all = open.result.transaction("saved").objectStore("saved").getAllKeys();
          all.onsuccess = () => {
            open.result.close();
            resolve(all.result.some((x) => String(x).startsWith(`["${k}"`)));
          };
        };
      }));
      return (await Promise.all(found)).includes(true);
    },
    key,
  );

async function spend(page: Page, account: string, amount: string, description: string) {
  await page.getByRole("button", { name: /^Registrar/ }).click();
  const sheet = page.getByRole("dialog", { name: "Registrar" });
  await sheet.getByLabel(/^Monto en/).fill(amount);
  await sheet.getByLabel("Cuenta").selectOption({ label: account });
  await sheet.getByLabel("Descripción").fill(description);
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
}

test("what is attached without a connection arrives after its transaction", async ({ page, context }) => {
  const m = unique();
  const account = `Papers ${m}`;
  await createAccount(page.request, account, 100_000);
  await install(page);
  await context.setOffline(true);
  await page.getByRole("button", { name: /^Registrar/ }).click();
  const sheet = page.getByRole("dialog", { name: "Registrar" });
  await sheet.getByLabel(/^Monto en/).fill("9000");
  await sheet.getByLabel("Cuenta").selectOption({ label: account });
  await sheet.getByLabel("Descripción").fill(`Paper ${m}`);
  await sheet.getByLabel("Archivos").setInputFiles([
    { name: "invoice.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.4 made up") },
    { name: "notes.txt", mimeType: "text/plain", buffer: Buffer.from("made up") },
  ]);
  await expect(sheet.locator(".file")).toHaveCount(2);
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("Guardado en este dispositivo")).toBeVisible();

  // Still here after opening it again, and one is not wanted anymore.
  await page.goto("/movimientos");
  await page.reload();
  await page.getByText(`Paper ${m}`).click();
  const edit = page.getByRole("dialog", { name: "Editar gasto" });
  await edit.getByRole("button", { name: "Quitar notes.txt" }).click();
  await edit.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(edit).toHaveCount(0);

  await context.setOffline(false);
  await expect(page.getByText("1 movimiento enviado")).toBeVisible({ timeout: 20_000 });
  await expect(page.locator("main")).toContainText("1 adjunto");
  const [saved] = (await inKeel(page, `paper ${m}`)) as (Tx & { files: { id: string; name: string }[] })[];
  expect(saved!.files.map((f) => f.name)).toEqual(["invoice.pdf"]);
});

/** The server answers, but the phone never finds out. */
const loseAnswers = (target: Page | BrowserContext, times = 1) =>
  target.route("**/api/transactions", async (r) => {
    await r.fetch();
    await r.abort();
  }, { times });

test("an expense without a connection shows up once, before and after sending it", async ({ page, context }, info) => {
  const m = unique();
  const account = `No signal ${m}`;
  const id = await createAccount(page.request, account, 100_000);
  await install(page);
  await context.setOffline(true);
  await spend(page, account, "12500", `Coffee ${m}`);
  await expect(page.getByText("Guardado en este dispositivo")).toBeVisible();
  await expect(page.getByText("Sin conexión con Keel.")).toBeVisible();

  // Closing and opening it, still without a connection.
  await page.goto("/movimientos");
  await page.reload();
  await expect(page.getByRole("heading", { name: "Por enviar" })).toBeVisible();
  await expect(page.getByText(`Coffee ${m}`)).toHaveCount(1);
  await expect(page.getByText("Lunch").first()).toBeVisible();
  await page.waitForTimeout(450);
  await page.screenshot({ path: `screenshots/${info.project.name}-offline.png` });
  // The days out of sight have an estimated height until one gets to them, and their rows would measure as if they overlapped.
  await page.evaluate(() => document.querySelectorAll<HTMLElement>(".day").forEach((d) => (d.style.contentVisibility = "visible")));
  const r = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"]).analyze();
  expect(r.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`)).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
  await page.goto(`/cuenta?id=${id}`);
  await expect(page.locator(".grand-total")).toHaveText(/87\.500/);
  expect(await inKeel(page, `coffee ${m}`)).toHaveLength(0);

  await page.goto("/movimientos");
  await context.setOffline(false);
  await expect(page.getByText("1 movimiento enviado")).toBeVisible({ timeout: 20_000 });
  await expect(page.getByRole("heading", { name: "Por enviar" })).toBeHidden();
  await expect(page.getByText(`Coffee ${m}`)).toHaveCount(1);
  await page.reload();
  await expect(page.getByText(`Coffee ${m}`)).toHaveCount(1);
  expect(await inKeel(page, `coffee ${m}`)).toHaveLength(1);
  expect(await balance(page, account)).toBe(87_500);
  await page.goto(`/cuenta?id=${id}`);
  await expect(page.locator(".grand-total")).toHaveText(/87\.500/);
});

test("it arrives once even if several answers are lost and two tabs send it", async ({ page, context }) => {
  const m = unique();
  const account = `Double ${m}`;
  await createAccount(page.request, account, 50_000);
  await install(page);
  const other = await context.newPage();
  await other.goto("/movimientos");
  await loseAnswers(context, 3);
  await spend(page, account, "8000", `Bread ${m}`);
  await expect(page.getByText("Guardado en este dispositivo")).toBeVisible();
  await expect.poll(() => balance(page, account)).toBe(42_000);
  await context.setOffline(true);
  await context.setOffline(false);
  await page.goto("/movimientos");
  await expect(page.getByRole("heading", { name: "Por enviar" })).toBeHidden({ timeout: 40_000 });
  for (const tab of [page, other]) {
    await tab.reload();
    await expect(tab.getByText(`Bread ${m}`)).toHaveCount(1);
    await expect(tab.getByRole("heading", { name: "Por enviar" })).toBeHidden();
  }
  expect(await inKeel(page, `bread ${m}`)).toHaveLength(1);
  expect(await balance(page, account)).toBe(42_000);
});

test("what is waiting can be corrected and discarded, even if it had arrived", async ({ page, context }) => {
  const m = unique();
  const account = `Fixed ${m}`;
  await createAccount(page.request, account, 90_000);
  await install(page);
  // The first one arrives without the phone knowing; then the network goes away.
  await context.route("**/api/transactions", async (r) => {
    await r.fetch();
    await context.setOffline(true);
    await r.abort();
  }, { times: 1 });
  await spend(page, account, "1000", `One ${m}`);
  await expect(page.getByText("Guardado en este dispositivo")).toBeVisible();
  await spend(page, account, "5000", `Two ${m}`);
  await expect(page.locator(".sheet")).toBeHidden();
  await page.goto("/movimientos");
  await page.getByRole("button", { name: new RegExp(`One ${m}`) }).click();
  let sheet = page.getByRole("dialog", { name: "Editar gasto" });
  await sheet.getByLabel(/^Monto en/).fill("1500");
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByText("−$ 1.500")).toBeVisible();
  await page.getByRole("button", { name: new RegExp(`Two ${m}`) }).click();
  sheet = page.getByRole("dialog", { name: "Editar gasto" });
  await sheet.getByRole("button", { name: "Descartar" }).click();
  await expect(page.getByText(`Two ${m}`)).toHaveCount(0);
  await context.setOffline(false);
  await expect(page.getByRole("heading", { name: "Por enviar" })).toBeHidden({ timeout: 20_000 });
  await expect.poll(() => balance(page, account)).toBe(88_500);
  expect(await inKeel(page, `one ${m}`)).toHaveLength(1);
  expect(await inKeel(page, `two ${m}`)).toHaveLength(0);
});

test("undoing one whose answer was lost also removes it from Keel", async ({ page, context }) => {
  const m = unique();
  const account = `Undone ${m}`;
  await createAccount(page.request, account, 20_000);
  await install(page);
  await context.route("**/api/transactions", async (r) => {
    await r.fetch();
    await context.setOffline(true);
    await r.abort();
  }, { times: 1 });
  await spend(page, account, "3000", `Mistake ${m}`);
  await page.getByRole("button", { name: "Deshacer" }).click();
  await expect(page.getByText("Gasto sin guardar")).toBeVisible();
  expect(await balance(page, account)).toBe(17_000);
  await context.setOffline(false);
  await expect.poll(() => balance(page, account), { timeout: 20_000 }).toBe(20_000);
});

test("if it was changed on both sides, it asks which one stays", async ({ page, context }, info) => {
  const m = unique();
  const account = `Clash ${m}`;
  const id = await createAccount(page.request, account, 100_000);
  await install(page);
  for (const [i, choice, left] of [[1, "Dejar el de Keel", 93_000], [2, "Dejar el de este dispositivo", 88_000]] as const) {
    const name = `Dinner${i} ${m}`;
    await context.route("**/api/transactions", async (r) => {
      await r.fetch();
      await context.setOffline(true);
      await r.abort();
    }, { times: 1 });
    await spend(page, account, "4000", name);
    await expect(page.locator(".sheet")).toBeHidden();
    const [saved] = await inKeel(page, name);
    await put(page.request, `/transactions/${saved!.id}`, {
      id: saved!.id, version: 1, date: today(), kind: "expense", account_id: id, to_account_id: null, amount: 7000_00, to_amount: null,
      category_id: null, description: name, note: "", tags: [], charges_gmf: false,
    });
    await page.getByRole("link", { name: "Movimientos" }).click();
    await page.getByRole("button", { name: new RegExp(name) }).first().click();
    const sheet = page.getByRole("dialog", { name: "Editar gasto" });
    await sheet.getByLabel(/^Monto en/).fill("5000");
    await sheet.getByRole("button", { name: "Guardar gasto" }).click();
    await expect(page.locator(".sheet")).toBeHidden();
    await context.setOffline(false);
    const conflict = page.getByRole("group", { name: "Dos versiones del mismo movimiento" });
    await expect(conflict).toBeVisible({ timeout: 20_000 });
    await expect(conflict.getByText("−$ 7.000")).toBeVisible();
    await expect(conflict.getByText("−$ 5.000")).toBeVisible();
    await page.waitForTimeout(450);
    await page.screenshot({ path: `screenshots/${info.project.name}-conflict.png` });
    await conflict.getByRole("button", { name: choice }).click();
    await expect(conflict).toBeHidden();
    await expect.poll(() => balance(page, account)).toBe(left);
    expect(await inKeel(page, name)).toHaveLength(1);
  }
});

test("what Keel does not accept waits for a correction", async ({ page, context }) => {
  const m = unique();
  const account = `Closed ${m}`;
  const id = await createAccount(page.request, account, 0);
  await install(page);
  await context.setOffline(true);
  await spend(page, account, "2000", `Taxi ${m}`);
  await expect(page.locator(".sheet")).toBeHidden();
  // Meanwhile, from another device.
  await put(page.request, `/accounts/${id}`, { version: 1, name: account, kind: "bank", charges_gmf: false, archived: true });
  await context.setOffline(false);
  await page.getByRole("link", { name: "1 movimiento por revisar" }).click({ timeout: 20_000 });
  await expect(page.getByText(/Keel no lo aceptó\. La cuenta está archivada/)).toBeVisible();
  await page.getByRole("button", { name: "Corregir" }).click();
  const sheet = page.getByRole("dialog", { name: "Editar gasto" });
  await sheet.getByLabel("Cuenta").selectOption({ label: "Cash box" });
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(page.getByRole("heading", { name: "Por enviar" })).toBeHidden();
  await expect.poll(async () => (await inKeel(page, `taxi ${m}`)).length).toBe(1);
});

test("with Keel stopped behind a proxy, or an answer that never comes, it is also kept", async ({ page, context }) => {
  const m = unique();
  const account = `Proxy ${m}`;
  await createAccount(page.request, account, 30_000);
  await install(page);
  await context.route("**/api/**", (r) => r.fulfill({ status: 502, contentType: "text/html", body: "<h1>Bad Gateway</h1>" }));
  await spend(page, account, "1000", `Proxy one ${m}`);
  await expect(page.getByText("Guardado en este dispositivo")).toBeVisible();
  await context.unroute("**/api/**");
  await expect.poll(() => balance(page, account), { timeout: 25_000 }).toBe(29_000);
  await expect(page.getByText("Sin conexión con Keel.")).toBeHidden();
  // The request leaves and nothing comes back.
  await context.route("**/api/transactions", () => {}, { times: 1 });
  await spend(page, account, "2000", `Proxy two ${m}`);
  await expect(page.locator(".sheet")).toBeHidden({ timeout: 12_000 });
  await expect.poll(() => balance(page, account), { timeout: 25_000 }).toBe(27_000);
  expect(await inKeel(page, `proxy two ${m}`)).toHaveLength(1);
});

test("every main screen opens without a connection", async ({ page, context }, info) => {
  await install(page);
  await context.setOffline(true);
  for (const [path, text] of [["/", "Tengo en cuentas"], ["/movimientos", "Lunch"], ["/cuentas", "North Bank"], ["/tarjetas", "Tarjetas"], ["/inversiones", "Inversiones"], ["/prestamos", "Préstamos"], ["/cuotas", "Cuotas"], ["/objetivos", "Objetivos"], ["/presupuestos", "Presupuestos"], ["/programados", "Programados"], ["/calendario", "Programar"], ["/ajustes", "Apariencia"], ["/sistema", "Listo para abrir sin conexión"]] as const) {
    await page.goto(path);
    await expect(page.locator("main").getByText(text).first()).toBeVisible();
    if (path === "/") await page.screenshot({ path: `screenshots/${info.project.name}-offline-dashboard.png` });
    await expect(page.getByRole("button", { name: "Reintentar" })).toHaveCount(0);
  }
  await page.goto("/movimientos");
  await page.getByRole("searchbox").fill("lunch");
  await expect(page.getByText("Weekly groceries")).toHaveCount(0);
  await expect(page.getByText("Lunch").first()).toBeVisible();
});

test("logging out erases the data of the device", async ({ browser, baseURL }) => {
  const context = await browser.newContext({ baseURL: baseURL!, storageState: { cookies: [], origins: [] }, serviceWorkers: "allow" });
  const page = await context.newPage();
  await post(context.request, "/session", { password: "a made-up password" });
  await install(page);
  await page.goto("/mi-cuenta");
  await page.getByRole("button", { name: "Cerrar sesión" }).click();
  await expect(page.getByLabel("Contraseña", { exact: true })).toBeVisible();
  expect(await kept(page, "accounts")).toBe(false);
  expect(await kept(page, "recent")).toBe(false);
  await context.setOffline(true);
  await page.goto("/");
  await expect(page.getByText("North Bank")).toHaveCount(0);
  await context.close();
});

test("the shortcut of the installed app opens the form", async ({ page }) => {
  await createExpense(page.request, await createAccount(page.request, `Atajo ${unique()}`, 0), 1, "x");
  await page.goto("/?registrar");
  await expect(page.getByRole("dialog", { name: "Registrar" }).getByLabel(/^Monto en/)).toBeFocused();
  await expect(page).toHaveURL(/\/$/);
});
