import AxeBuilder from "@axe-core/playwright";
import { expect, type Page, test } from "@playwright/test";
import { Google } from "./google.ts";
import { addAccount, begin, device, PHRASE } from "./people.ts";

const connect = (page: Page) => page.getByRole("button", { name: "Conectar Google Drive" });
const START = "Empieza por tus cuentas";

test("the first visit offers Google Drive, and the data of the other device arrives", async ({ browser }) => {
  const google = new Google();
  const [phone, laptop] = [await device(browser, google), await device(browser, google)];
  await addAccount(phone, "River Bank");
  await begin(phone);

  await laptop.goto("/");
  await connect(laptop).click();
  // There is nothing here to replace.
  await expect(laptop.getByText("se reemplaza")).toHaveCount(0);
  await laptop.getByLabel("Frase").fill(PHRASE);
  await laptop.getByRole("button", { name: "Abrir mis datos" }).click();
  await expect(laptop.getByText("Este dispositivo ya está conectado")).toBeVisible();
  await expect(laptop.locator("main").getByRole("link", { name: "River Bank" }).first()).toBeVisible();
});

test("who begins shares from the first visit, and is not asked again", async ({ browser }) => {
  const page = await device(browser, new Google());
  await begin(page, "/");
  await page.goto("/");
  await expect(page.getByRole("heading", { name: START })).toBeVisible();
  await expect(connect(page)).toHaveCount(0);
});

test("the first visit can go on without an account, and it is remembered", async ({ browser }) => {
  const page = await device(browser, new Google());
  await page.setViewportSize({ width: 360, height: 740 });
  await page.goto("/");
  await expect(connect(page)).toBeVisible();
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
  await page.getByRole("button", { name: "Seguir sin cuenta" }).click();
  await expect(page.getByRole("heading", { name: START })).toBeVisible();
  await page.reload();
  await expect(page.getByRole("heading", { name: START })).toBeVisible();
  await expect(connect(page)).toHaveCount(0);
  // It stays where it was.
  await page.goto("/datos");
  await expect(connect(page)).toBeVisible();
});

test("who already has accounts is not interrupted", async ({ browser }) => {
  const page = await device(browser, new Google());
  await addAccount(page, "River Bank");
  await page.goto("/");
  await expect(page.locator("main").getByRole("link", { name: "River Bank" }).first()).toBeVisible();
  await expect(connect(page)).toHaveCount(0);
});
