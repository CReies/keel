import { expect, test, type APIRequestContext, type Page, type PlaywrightWorkerArgs } from "@playwright/test";
import { addPerson, createAccount, PASSWORD, post, unique } from "./data.ts";

const NOBODY = { cookies: [], origins: [] };

async function enter(page: Page, name: string, password = PASSWORD) {
  // "Mi cuenta" also has a field with the user: first it has to be gone.
  const field = page.getByLabel("Contraseña", { exact: true });
  await field.waitFor();
  await page.getByLabel("Usuario").fill(name);
  await field.fill(password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
}

test("someone invited creates their password and sees only their own", async ({ page, browser, baseURL }, info) => {
  const name = `guest-${unique()}`;
  await page.goto("/ajustes");
  await page.getByRole("link", { name: /^Sistema/ }).click();
  await page.getByRole("link", { name: /^Usuarios/ }).click();
  await page.getByRole("button", { name: "Invitar a alguien" }).click();
  const sheet = page.getByRole("dialog");
  await sheet.getByLabel("Usuario").fill("admin");
  await sheet.getByRole("button", { name: "Crear el código" }).click();
  await expect(sheet.getByText("Ya hay un usuario con ese nombre.")).toBeVisible();
  await sheet.getByLabel("Usuario").fill(name);
  await sheet.getByRole("button", { name: "Crear el código" }).click();
  const code = await sheet.locator(".invitation-code").textContent();
  expect(code).toMatch(/^[0-9a-f]{10}$/);
  await sheet.getByRole("button", { name: "Listo" }).click();
  const row = page.getByRole("button", { name: new RegExp(name) });
  await expect(row).toContainText("Falta que use su código");

  const context = await browser.newContext({ baseURL: baseURL!, storageState: NOBODY });
  const theirs = await context.newPage();
  await theirs.goto("/movimientos");
  await theirs.waitForTimeout(450);
  await theirs.screenshot({ path: `screenshots/${info.project.name}-login.png` });
  await theirs.getByRole("button", { name: "Tengo un código" }).click();
  // As it is read aloud.
  await theirs.getByLabel("Código").fill(`${code!.slice(0, 5)} ${code!.slice(5)}`);
  await theirs.getByLabel("Contraseña", { exact: true }).fill("short");
  await theirs.getByRole("button", { name: "Crear contraseña" }).click();
  await expect(theirs.getByText("Le faltan caracteres: mínimo 10.")).toBeVisible();
  await theirs.getByLabel("Contraseña", { exact: true }).fill(PASSWORD);
  await theirs.waitForTimeout(450);
  await theirs.screenshot({ path: `screenshots/${info.project.name}-login-code.png` });
  await theirs.getByRole("button", { name: "Crear contraseña" }).click();
  await expect(theirs.getByText(`Para entrar otra vez, tu usuario es «${name}»`)).toBeVisible();
  await theirs.goto("/");
  await expect(theirs.getByRole("heading", { name: "Empieza por tus cuentas" })).toBeVisible();
  await expect(theirs.getByText("North Bank")).toHaveCount(0);

  // The address of the administrator does not open anything either.
  await theirs.goto("/usuarios");
  await expect(theirs.getByRole("heading", { name: "Sistema" })).toBeVisible();
  await expect(theirs.getByRole("link", { name: /^Usuarios/ })).toHaveCount(0);
  expect((await theirs.request.get("/api/users")).status()).toBe(403);

  // Another code: the password stops working and the open session closes.
  await page.reload();
  await expect(row).toContainText("Con acceso");
  await row.click();
  await sheet.getByRole("button", { name: "Dar un código nuevo" }).click();
  const another = await sheet.locator(".invitation-code").textContent();
  expect(another).not.toBe(code);
  await sheet.getByRole("button", { name: "Listo" }).click();
  await theirs.goto("/");
  await enter(theirs, name);
  await expect(theirs.getByRole("alert")).toBeVisible();
  await theirs.getByRole("button", { name: "Tengo un código" }).click();
  await theirs.getByLabel("Código").fill(another!);
  await theirs.getByLabel("Contraseña", { exact: true }).fill(`${PASSWORD} 2`);
  await theirs.getByRole("button", { name: "Crear contraseña" }).click();
  await expect(theirs.getByRole("heading", { name: "Empieza por tus cuentas" })).toBeVisible();

  await row.click();
  await sheet.getByRole("button", { name: "Desactivar" }).click();
  await expect(page.getByText(`${name} ya no puede entrar`)).toBeVisible();
  await expect(row).toContainText("Desactivado");
  await theirs.goto("/");
  await enter(theirs, name, `${PASSWORD} 2`);
  await expect(theirs.getByRole("alert")).toContainText("Tu usuario está desactivado.");
  await row.click();
  await expect(sheet.getByRole("button", { name: "Dar un código nuevo" })).toHaveCount(0);
  await sheet.getByRole("button", { name: "Reactivar" }).click();
  await expect(row).toContainText("Con acceso");
  await enter(theirs, name, `${PASSWORD} 2`);
  await expect(theirs.getByRole("heading", { name: "Empieza por tus cuentas" })).toBeVisible();
  await context.close();
});

test("changes their name and password, and closes the other sessions", async ({ page, browser, playwright, baseURL }) => {
  const person = await addPerson(page.request, playwright, baseURL!);
  const context = await browser.newContext({ baseURL: baseURL!, storageState: NOBODY });
  const theirs = await context.newPage();
  await theirs.goto("/mi-cuenta");
  await enter(theirs, person.name);
  await expect(theirs.getByRole("heading", { name: "Mi cuenta" })).toBeVisible();
  await expect(theirs.getByText("Esta sesión")).toHaveCount(1);
  await expect(theirs.getByText("Phone", { exact: false }).first()).toBeVisible();

  const name = `renamed-${unique()}`;
  await theirs.getByLabel("Usuario").fill("admin");
  await theirs.getByRole("button", { name: "Guardar" }).click();
  await expect(theirs.getByText("Ya hay un usuario con ese nombre.")).toBeVisible();
  await theirs.getByLabel("Usuario").fill(name);
  await theirs.getByRole("button", { name: "Guardar" }).click();
  await expect(theirs.getByText(`Ahora entras como «${name}»`)).toBeVisible();
  await expect(theirs.getByRole("button", { name: "Guardar" })).toHaveCount(0);

  await theirs.getByRole("button", { name: "Cambiar la contraseña" }).click();
  const sheet = theirs.getByRole("dialog");
  await sheet.getByLabel("Contraseña actual", { exact: true }).fill("not this one");
  await sheet.getByLabel("Contraseña nueva", { exact: true }).fill(`${PASSWORD} 3`);
  await sheet.getByRole("button", { name: "Cambiar la contraseña" }).click();
  await expect(sheet.getByText("Esa no es tu contraseña actual.")).toBeVisible();
  await sheet.getByLabel("Contraseña actual", { exact: true }).fill(PASSWORD);
  await sheet.getByRole("button", { name: "Cambiar la contraseña" }).click();
  await expect(theirs.getByText("Contraseña cambiada")).toBeVisible();
  await expect(sheet).toHaveCount(0);
  // The phone went out; this one stays.
  expect((await person.api.get("/api/accounts")).status()).toBe(401);
  await expect(theirs.getByRole("button", { name: /^Cerrar la sesión de/ })).toHaveCount(0);

  await theirs.getByRole("button", { name: "Cerrar sesión" }).click();
  await enter(theirs, name, `${PASSWORD} 3`);
  await expect(theirs.getByRole("heading", { name: "Empieza por tus cuentas" })).toBeVisible();
  await context.close();
  await person.api.dispose();
});

test.describe("on a shared device", () => {
  test.use({ serviceWorkers: "allow", storageState: NOBODY });

  /** Two people with an account each, and one of them with something to send. */
  async function prepare(page: Page, playwright: PlaywrightWorkerArgs["playwright"], baseURL: string, session: string) {
    const admin = await playwright.request.newContext({ baseURL, storageState: session });
    const m = unique();
    const ana = await addPerson(admin, playwright, baseURL, `ana-${m}`);
    const leo = await addPerson(admin, playwright, baseURL, `leo-${m}`);
    await createAccount(ana.api, `Purse ${m}`, 100_000);
    await createAccount(leo.api, `Piggy bank ${m}`, 50_000);
    await page.goto("/");
    await enter(page, ana.name);
    await expect(page.getByText(`Purse ${m}`).first()).toBeVisible();
    return { m, ana, leo, admin };
  }
  const sent = async (api: APIRequestContext, text: string) =>
    (await (await api.get(`/api/transactions?text=${encodeURIComponent(text)}`)).json()).transactions.length as number;
  async function spend(page: Page, account: string, description: string) {
    await page.getByRole("button", { name: /^Registrar/ }).click();
    const sheet = page.getByRole("dialog", { name: "Registrar" });
    await sheet.getByLabel(/^Monto en/).fill("2000");
    await sheet.getByLabel("Cuenta").selectOption({ label: account });
    await sheet.getByLabel("Descripción").fill(description);
    await sheet.getByRole("button", { name: "Guardar gasto" }).click();
    await expect(page.getByText("Guardado en este dispositivo")).toBeVisible();
    await expect(page.locator(".sheet")).toBeHidden();
  }

  test("what one was waiting to send is neither seen nor sent by the next one", async ({ page, context, playwright, baseURL }, info) => {
    const { m, ana, leo } = await prepare(page, playwright, baseURL!, info.config.metadata.session);
    // Keel does not take it for now, but the rest works.
    await context.route("**/api/transactions", (r) => (r.request().method() === "POST" ? r.abort() : r.fallback()));
    await spend(page, `Purse ${m}`, `Secret ${m}`);
    const other = await context.newPage();
    await other.goto("/cuentas");
    await expect(other.getByText(`Purse ${m}`).first()).toBeVisible();

    await page.goto("/mi-cuenta");
    await expect(page.getByText(/Tienes 1 movimiento por enviar/)).toBeVisible();
    await page.getByRole("button", { name: "Cerrar sesión" }).click();
    await expect(page.getByLabel("Usuario")).toBeVisible();
    // The other tab does not stay with the data of who left.
    await expect(other.getByLabel("Usuario")).toBeVisible();
    await expect(other.getByText(`Purse ${m}`)).toHaveCount(0);
    await context.unroute("**/api/transactions");

    await enter(page, leo.name);
    await expect(page.getByText(`Piggy bank ${m}`).first()).toBeVisible();
    await page.goto("/movimientos");
    await expect(page.getByRole("heading", { name: "Movimientos" })).toBeVisible();
    await expect(page.getByText(`Secret ${m}`)).toHaveCount(0);
    await expect(page.getByRole("heading", { name: "Por enviar" })).toHaveCount(0);
    await other.reload();
    await expect(other.getByText(`Piggy bank ${m}`).first()).toBeVisible();
    await context.setOffline(true);
    await context.setOffline(false);
    await page.waitForTimeout(3000);
    expect(await sent(leo.api, `Secret ${m}`)).toBe(0);
    expect(await sent(ana.api, `Secret ${m}`)).toBe(0);

    // When she comes back, it leaves with her session and once.
    await page.goto("/mi-cuenta");
    await page.getByRole("button", { name: "Cerrar sesión" }).click();
    await enter(page, ana.name);
    await expect.poll(() => sent(ana.api, `Secret ${m}`), { timeout: 20_000 }).toBe(1);
    expect(await sent(leo.api, `Secret ${m}`)).toBe(0);
  });

  test("a tab that did not notice the change does not write in the account of the other one", async ({ page, context, playwright, baseURL }, info) => {
    const { m, ana, leo } = await prepare(page, playwright, baseURL!, info.config.metadata.session);
    await page.getByRole("button", { name: /^Registrar/ }).click();
    const sheet = page.getByRole("dialog", { name: "Registrar" });
    await sheet.getByLabel(/^Monto en/).fill("2000");
    await sheet.getByLabel("Descripción").fill(`Mistaken ${m}`);
    // The session changes without the page finding out: the cookies are of the whole browser.
    await post(context.request, "/session", { name: leo.name, password: PASSWORD });
    await sheet.getByRole("button", { name: "Guardar gasto" }).click();
    await expect(page.getByText(`Piggy bank ${m}`).first()).toBeVisible({ timeout: 15_000 });
    await expect(page.getByText(`Purse ${m}`)).toHaveCount(0);
    expect(await sent(leo.api, `Mistaken ${m}`)).toBe(0);
    // It was not lost either.
    await page.goto("/mi-cuenta");
    await page.getByRole("button", { name: "Cerrar sesión" }).click();
    await enter(page, ana.name);
    await expect.poll(() => sent(ana.api, `Mistaken ${m}`), { timeout: 20_000 }).toBe(1);
    expect(await sent(leo.api, `Mistaken ${m}`)).toBe(0);
  });

  test("without a connection only the last one is seen", async ({ page, context, playwright, baseURL }, info) => {
    const { m, leo } = await prepare(page, playwright, baseURL!, info.config.metadata.session);
    await page.evaluate(() => navigator.serviceWorker.ready);
    await page.goto("/mi-cuenta");
    await page.getByRole("button", { name: "Cerrar sesión" }).click();
    await enter(page, leo.name);
    await expect(page.getByText(`Piggy bank ${m}`).first()).toBeVisible();
    await page.waitForTimeout(1500);
    await context.setOffline(true);
    await page.goto("/cuentas");
    await expect(page.getByText(`Piggy bank ${m}`).first()).toBeVisible();
    await expect(page.getByText(`Purse ${m}`)).toHaveCount(0);
  });

  test("what was waiting from before there were users only goes to the administrator", async ({ page, playwright, baseURL }, info) => {
    const { m, admin, leo } = await prepare(page, playwright, baseURL!, info.config.metadata.session);
    const account_id = await createAccount(admin, `Old wallet ${m}`, 10_000);
    await page.evaluate(
      ([id, account, text]) =>
        new Promise<void>((resolve, reject) => {
          const open = indexedDB.open("keel", 10);
          open.onupgradeneeded = () => {
            open.result.createObjectStore("saved", { keyPath: "key" });
            open.result.createObjectStore("outbox", { keyPath: "id" });
          };
          open.onerror = () => reject(open.error);
          open.onsuccess = () => {
            const t = open.result.transaction("outbox", "readwrite");
            const date = new Date(Date.now() - 5 * 3600_000).toISOString().slice(0, 10);
            t.objectStore("outbox").put({
              id, revision: "1", attempted: true, error: { code: "other_user" },
              input: { id, version: 0, date, kind: "expense", account_id: account, to_account_id: null, amount: 100_00, to_amount: null, category_id: null, description: text, note: "", tags: [], charges_gmf: false },
            });
            t.oncomplete = () => (open.result.close(), resolve());
          };
        }),
      [crypto.randomUUID(), account_id, `Before ${m}`] as const,
    );
    const change = async (name: string) => {
      await page.goto("/mi-cuenta");
      await page.getByRole("button", { name: "Cerrar sesión" }).click();
      await enter(page, name);
      await expect(page.getByRole("navigation", { name: "Principal" })).toBeVisible();
    };
    await change(leo.name);
    await page.waitForTimeout(1500);
    expect(await sent(leo.api, `Before ${m}`)).toBe(0);
    await change("admin");
    await expect.poll(() => sent(admin, `Before ${m}`), { timeout: 20_000 }).toBe(1);
    expect(await sent(leo.api, `Before ${m}`)).toBe(0);
  });
});

test("the notices of others open as a text, also without the page", async ({ page }) => {
  await page.goto("/sistema");
  const link = page.getByRole("link", { name: "Licencias" });
  await expect(link).toHaveAttribute("href", "/licencias.txt");
  const answer = await page.request.get("/licencias.txt");
  expect(answer.headers()["content-type"]).toContain("text/plain");
  expect(await answer.text()).toContain("The Ancizar Sans Project Authors");
});
