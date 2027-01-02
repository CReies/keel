import { expect, type Page, test } from "@playwright/test";
import { Google } from "./google.ts";
import { addAccount, begin, device, go, PHRASE } from "./people.ts";

const account = (page: Page, name: string) => page.locator("main").getByRole("link", { name: new RegExp(name) });

test("two browsers end up with the same, and Drive cannot read it", async ({ browser }) => {
  const google = new Google();
  const [phone, laptop] = [await device(browser, google), await device(browser, google)];
  await addAccount(phone, "River Bank");
  await phone.goto("/datos");
  // Nothing goes out before the person has the code.
  expect(google.files).toHaveLength(0);
  await begin(phone);

  await addAccount(laptop, "Old Bank");
  await laptop.goto("/datos");
  await laptop.getByRole("button", { name: "Conectar Google Drive" }).click();
  await laptop.getByLabel("Frase").fill("tres gatos en el tejado");
  await laptop.getByRole("button", { name: "Abrir mis datos" }).click();
  await expect(laptop.getByText("No abre con eso")).toBeVisible();
  await laptop.getByLabel("Frase").fill(PHRASE);
  await laptop.getByRole("button", { name: "Abrir mis datos" }).click();
  await expect(laptop.getByText("Guardado en Drive")).toBeVisible();
  await go(laptop, "/cuentas");
  await expect(account(laptop, "River Bank")).toContainText("150.000");
  await expect(account(laptop, "Old Bank")).toHaveCount(0);

  // It goes up by itself, and the other one brings it when it is asked.
  await laptop.getByRole("button", { name: "Agregar cuenta" }).click();
  await laptop.getByLabel("Nombre").fill("Cash box");
  await laptop.getByLabel("Saldo inicial").fill("20000");
  const files = google.files.length;
  await laptop.getByRole("button", { name: "Guardar cuenta" }).click();
  await expect.poll(() => google.files.length, { timeout: 15_000 }).toBeGreaterThan(files);
  await phone.getByRole("button", { name: "Sincronizar ahora" }).click();
  await go(phone, "/cuentas");
  await expect(account(phone, "Cash box")).toContainText("20.000");

  const all = Buffer.concat(google.files.map((f) => f.bytes)).toString("latin1");
  for (const secret of ["River Bank", "Cash box", "SQLite", "gatos"]) expect(all).not.toContain(secret);
});

test("the recovery code opens it, and the hour of Google ending loses nothing", async ({ browser }) => {
  const google = new Google();
  const [phone, laptop] = [await device(browser, google), await device(browser, google)];
  await addAccount(phone, "River Bank");
  const code = await begin(phone);

  await laptop.goto("/datos");
  await laptop.getByRole("button", { name: "Conectar Google Drive" }).click();
  await laptop.getByRole("button", { name: "Olvidé la frase" }).click();
  await laptop.getByLabel("Código de recuperación").fill(code.toLowerCase());
  await laptop.getByRole("button", { name: "Abrir mis datos" }).click();
  await expect(laptop.getByText("Guardado en Drive")).toBeVisible();

  google.answers = 401;
  await phone.getByRole("button", { name: "Sincronizar ahora" }).click();
  await expect(phone.getByText("Google pide entrar de nuevo")).toBeVisible();
  await go(phone, "/cuentas");
  await expect(account(phone, "River Bank")).toBeVisible();
  google.answers = undefined;
  // As when opening Keel another day.
  await phone.goto("/datos");
  await phone.getByRole("button", { name: "Reconectar con Google" }).click();
  await expect(phone.getByText("Guardado en Drive")).toBeVisible();
  // What the other one had already downloaded is not downloaded again.
  google.downloaded = [];
  await laptop.goto("/datos");
  await laptop.getByRole("button", { name: "Reconectar con Google" }).click();
  await expect(laptop.getByText("Guardado en Drive")).toBeVisible();
  expect(new Set(google.downloaded)).toEqual(new Set(["keyring"]));
});

test("looking for what other people left does not touch how the device shares", async ({ browser }) => {
  const google = new Google();
  const phone = await device(browser, google);
  await addAccount(phone, "River Bank");
  await begin(phone);
  const databases = () => phone.evaluate(async () => (await indexedDB.databases()).filter((d) => /sharing|drive/.test(d.name!)).map((d) => `${d.name} ${d.version}`).toSorted());
  const own = ["keel-drive 10", "keel-sharing 10"];
  expect(await databases()).toEqual(own);
  // Without the name of who was in, Keel looks for what other people left in this browser.
  await phone.evaluate(() => localStorage.clear());
  await phone.reload();
  await expect(phone.getByRole("button", { name: "Reconectar con Google" })).toBeVisible();
  await phone.reload();
  await phone.getByRole("button", { name: "Reconectar con Google" }).click();
  await expect(phone.getByText("Guardado en Drive")).toBeVisible();
  expect(await databases()).toEqual(own);
});

test("the tab that takes Keel from another one goes on sharing", async ({ browser }) => {
  const google = new Google();
  const page = await device(browser, google);
  await addAccount(page, "River Bank");
  await begin(page);
  const second = await page.context().newPage();
  await second.goto("/datos");
  await second.getByRole("button", { name: "Usar aquí" }).click();
  await second.getByRole("button", { name: "Reconectar con Google" }).click();
  await expect(second.getByText("Guardado en Drive")).toBeVisible();
});
